package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

public interface MediaScanner {
    void scan(byte[] data);
    default boolean skipped() { return false; }
}

@Component
@Profile("mysql")
class ClamScanner implements MediaScanner {
    private final String host;
    private final int port;
    private final boolean skip;

    ClamScanner(@Value("${CLAMD_HOST:}") String host, @Value("${CLAMD_PORT:3310}") int port,
                @Value("${DY_LOCAL_SKIP_CLAMAV:false}") boolean skip,
                @Value("${server.address:}") String bind) {
        if (skip && !"127.0.0.1".equals(bind))
            throw new IllegalStateException("Skipping ClamAV requires server.address=127.0.0.1");
        if (skip) System.getLogger(ClamScanner.class.getName()).log(System.Logger.Level.WARNING,
            "Local development only: ClamAV scanning disabled. Use trusted test files only.");
        this.skip = skip;
        this.host = host;
        this.port = port;
    }

    public boolean skipped() { return skip; }

    public void scan(byte[] data) {
        if (skip) return;
        if (host.isBlank()) throw new ApiProblem(503, "SCAN_UNAVAILABLE");
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(15000);
            var output = new DataOutputStream(socket.getOutputStream());
            output.writeBytes("zINSTREAM\0");
            output.writeInt(data.length);
            output.write(data);
            output.writeInt(0);
            output.flush();
            var input = socket.getInputStream();
            var reply = new java.io.ByteArrayOutputStream();
            while (reply.size() < 512) {
                int next = input.read();
                if (next < 0) throw new IOException();
                if (next == 0) break;
                reply.write(next);
            }
            String result = reply.toString(StandardCharsets.US_ASCII);
            if (result.endsWith(" FOUND")) throw ApiProblem.invalid();
            if (!"stream: OK".equals(result)) throw new IOException();
        } catch (IOException e) {
            throw new ApiProblem(503, "SCAN_UNAVAILABLE");
        }
    }
}
