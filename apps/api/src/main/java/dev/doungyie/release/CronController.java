package dev.doungyie.release;

import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static java.nio.charset.StandardCharsets.UTF_8;

@RestController
@Profile("mysql & cron")
class CronController {
    private final ReleaseService releases;
    private final byte[] secret;

    CronController(ReleaseService releases, @Value("${DY_CRON_SECRET}") String key) {
        if (!key.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid cron secret");
        this.secret=key.getBytes(UTF_8);
        this.releases=releases;
    }

    @PostMapping("/internal/release-due")
    ResponseEntity<Void> check(@RequestHeader(name="X-DY-Cron", defaultValue="") String supplied) {
        if (!MessageDigest.isEqual(secret,supplied.getBytes(UTF_8))) return ResponseEntity.status(403).build();
        releases.releaseDue();
        return ResponseEntity.noContent().build();
    }
}
