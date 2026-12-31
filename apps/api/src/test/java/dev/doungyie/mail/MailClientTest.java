package dev.doungyie.mail;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MailClientTest {
    @Test
    void refusesPlaintextAndNeverAuthenticatesWithoutStartTls() throws Exception {
        assertThrows(IllegalArgumentException.class,()->new MailClient("localhost",25,"plain","demo","demo","a@example.test"));
        try (var server=new ServerSocket(0,1,InetAddress.getLoopbackAddress());
             var executor=Executors.newSingleThreadExecutor()) {
            server.setSoTimeout(6000);
            var listener=executor.submit(()->{
                try(var peer=server.accept()) {
                    peer.setSoTimeout(6000);
                    var in=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.US_ASCII));
                    var out=new PrintWriter(peer.getOutputStream(),true,StandardCharsets.US_ASCII);
                    out.print("220 localhost SMTP\r\n");
                    out.flush();
                    assertTrue(in.readLine().startsWith("EHLO"));
                    out.print("250-localhost\r\n250 AUTH LOGIN PLAIN\r\n");
                    out.flush();
                    String next=in.readLine();
                    assertTrue(next==null || next.equals("QUIT"));
                    if (next!=null) { out.print("221 Bye\r\n"); out.flush(); }
                }
                return null;
            });
            var client=new MailClient(server.getInetAddress().getHostAddress(),server.getLocalPort(),
                "starttls","fixture","fixture","a@example.test");
            assertNotEquals(MailClient.Result.SENT,client.send("fixture","b@example.test","Test","Test"));
            listener.get();
        }
    }
}
