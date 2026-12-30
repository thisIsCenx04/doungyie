package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("mysql")
class MediaFiles {
    static final int MAX = 10 * 1024 * 1024;
    private final MediaScanner scanner;

    MediaFiles(MediaScanner scanner) { this.scanner = scanner; }

    boolean skipped() { return scanner.skipped(); }

    void scanPreviouslySkipped(byte[] bytes) {
        if (!scanner.skipped()) scanner.scan(bytes);
    }

    byte[] prepare(InputStream stream, String type) {
        if (type == null || !Set.of("image/jpeg","image/png","audio/mpeg","audio/wav").contains(type))
            throw ApiProblem.invalid();
        int limit = type.startsWith("image/") ? MAX / 2 : MAX;
        try {
            byte[] input = stream.readNBytes(limit + 1);
            check(input, limit);
            scanner.scan(input);
            byte[] clean = switch (type) {
                case "image/jpeg" -> image(input, "JPEG");
                case "image/png" -> image(input, "PNG");
                case "audio/wav" -> wave(input);
                default -> mp3(input);
            };
            check(clean, limit);
            return clean;
        } catch (ApiProblem e) {
            throw e;
        } catch (Exception invalid) {
            throw ApiProblem.invalid();
        }
    }

    private void check(byte[] data, int limit) {
        if (data.length == 0) throw ApiProblem.invalid();
        if (data.length > limit) throw new ApiProblem(413, "FILE_TOO_LARGE");
    }

    private byte[] image(byte[] input, String format) throws IOException {
        try (var source = new MemoryCacheImageInputStream(new ByteArrayInputStream(input))) {
            var reader = ImageIO.getImageReadersByFormatName(format).next();
            try {
                reader.setInput(source, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > 16000000) throw ApiProblem.invalid();
                var image = reader.read(0);
                var bytes = new ByteArrayOutputStream();
                try (var sink = new MemoryCacheImageOutputStream(bytes)) {
                    if (!ImageIO.write(image, format, sink)) throw ApiProblem.invalid();
                }
                return bytes.toByteArray();
            } finally {
                reader.dispose();
            }
        }
    }

    private byte[] wave(byte[] input) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var audio = AudioSystem.getAudioInputStream(new ByteArrayInputStream(input))) {
            var format = audio.getFormat();
            if (!AudioSystem.getAudioFileFormat(new ByteArrayInputStream(input)).getType().equals(AudioFileFormat.Type.WAVE)
                || !Set.of(AudioFormat.Encoding.PCM_SIGNED, AudioFormat.Encoding.PCM_UNSIGNED).contains(format.getEncoding())
                || format.getChannels() < 1 || format.getChannels() > 2 || audio.getFrameLength() <= 0
                || format.getFrameSize() <= 0 || audio.getFrameLength() * format.getFrameSize() > input.length)
                throw ApiProblem.invalid();
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, out);
            if (out.size() < 44 + audio.getFrameLength() * format.getFrameSize()) throw ApiProblem.invalid();
        }
        return out.toByteArray();
    }

    private byte[] mp3(byte[] input) throws Exception {
        // Remove ID3 tags before decoding. Never let the decoder allocate based on an untrusted tag size.
        int offset = 0;
        if (input.length >= 10 && input[0]=='I' && input[1]=='D' && input[2]=='3') {
            int size = 0;
            for (int i = 6; i <= 9; i++) {
                if (input[i] < 0) throw ApiProblem.invalid();
                size = (size << 7) | input[i];
            }
            offset = size + 10;
        }
        int end = input.length;
        if (end >= 128 && input[end-128]=='T' && input[end-127]=='A' && input[end-126]=='G') end -= 128;
        if (offset + 4 > end || input[offset] != -1 || (input[offset+1] & 0xe0) != 0xe0)
            throw ApiProblem.invalid();
        var frames = new Bitstream(new ByteArrayInputStream(input,offset,end-offset));
        var decoder = new Decoder();
        int count = 0;
        try {
            for (var header = frames.readFrame(); header != null; header = frames.readFrame()) {
                if (header.layer() != 3 || ++count > 60000) throw ApiProblem.invalid();
                decoder.decodeFrame(header,frames);
                frames.closeFrame();
            }
        } finally {
            frames.close();
        }
        if (count < 2) throw ApiProblem.invalid();
        return java.util.Arrays.copyOfRange(input,offset,end);
    }
}
