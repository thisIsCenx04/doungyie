package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.sound.sampled.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MediaFilesTest {
    @Test
    void validatesPcmAndRejectsDisguisedFiles() throws Exception {
        var media = new MediaFiles(data -> {});
        var silence = new AudioInputStream(new ByteArrayInputStream(new byte[1600]),
            new AudioFormat(8000,16,1,true,false),800);
        var out = new ByteArrayOutputStream();
        AudioSystem.write(silence,AudioFileFormat.Type.WAVE,out);
        byte[] wav = out.toByteArray();
        assertArrayEquals(wav,media.prepare(new ByteArrayInputStream(wav),"audio/wav"));
        for (String type : new String[]{"audio/mpeg","image/jpeg","image/png","text/html"})
            assertThrows(ApiProblem.class,()->media.prepare(new ByteArrayInputStream(wav),type));
        assertThrows(ApiProblem.class,()->media.prepare(new ByteArrayInputStream(wav,0,80),"audio/wav"));
    }

    @Test
    void stripsJpegMetadata() throws Exception {
        var out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3,3,1), "jpeg", out);
        var tagged = new ByteArrayOutputStream();
        tagged.write(out.toByteArray(),0,2);
        tagged.write(new byte[]{-1,-31,0,12,'E','x','i','f',0,0,'T','E','S','T'});
        tagged.write(out.toByteArray(),2,out.size()-2);
        byte[] clean = new MediaFiles(data -> {}).prepare(new ByteArrayInputStream(tagged.toByteArray()),"image/jpeg");
        assertFalse(new String(clean,java.nio.charset.StandardCharsets.ISO_8859_1).contains("Exif"));
        assertEquals(3,javax.imageio.ImageIO.read(new ByteArrayInputStream(clean)).getWidth());
    }

    @Test
    void scannerRequiresAnExplicitCleanResponse() throws Exception {
        try (var server = new java.net.ServerSocket(0,1,java.net.InetAddress.getLoopbackAddress());
             var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            server.setSoTimeout(5000);
            var scanner = new ClamScanner(server.getInetAddress().getHostAddress(),server.getLocalPort(),false,"");
            for (String result : new String[]{"stream: OK","stream: test FOUND","stream: ERROR"}) {
                var response = executor.submit(() -> {
                    try (var peer = server.accept()) {
                        peer.setSoTimeout(5000);
                        var in = new java.io.DataInputStream(peer.getInputStream());
                        assertArrayEquals("zINSTREAM\0".getBytes(),in.readNBytes(10));
                        assertEquals(1,in.readInt());
                        assertEquals(42,in.read());
                        assertEquals(0,in.readInt());
                        peer.getOutputStream().write((result+"\0").getBytes());
                    }
                    return null;
                });
                if (result.endsWith("OK")) scanner.scan(new byte[]{42});
                else assertThrows(ApiProblem.class,()->scanner.scan(new byte[]{42}));
                response.get();
            }
        }
    }

    @Test
    void skippingIsExplicitAndRequiresLocalBinding() {
        for (String bind : new String[]{"","0.0.0.0","::"})
            assertThrows(IllegalStateException.class,()->new ClamScanner("",3310,true,bind));
        var scanner = new ClamScanner("",3310,true,"127.0.0.1");
        assertTrue(scanner.skipped());
        scanner.scan(new byte[1]);
        assertThrows(ApiProblem.class,()->new MediaFiles(scanner).prepare(
            new ByteArrayInputStream(new byte[]{1,2,3}),"image/png"));
    }

    @Test
    void missingServicesFailClosed() {
        assertThrows(ApiProblem.class,()->new ClamScanner("",3310,false,"127.0.0.1").scan(new byte[1]));
        assertThrows(ApiProblem.class,()->new CloudinaryStore("").put("test",new byte[1]));
    }
}
