package dev.doungyie.audit;

import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Service
@Profile("mysql")
public class LetterActivity {
    private final JdbcClient db;
    private final Clock clock;

    public LetterActivity(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    // Called within the transaction that changed the letter, including before deletion.
    public void record(long letter, String event) {
        db.sql("""
            INSERT INTO letter_activity(owner_id,letter_suffix,event_type,occurred_at)
            SELECT owner_id,RIGHT(public_id,8),?,? FROM letters WHERE id=?
            """).params(event, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC), letter).update();
    }

    record Entry(String event, String reference, Instant occurredAt) {}

    List<Entry> recent(long owner) {
        return db.sql("""
            SELECT event_type,letter_suffix,occurred_at FROM letter_activity
            WHERE owner_id=? ORDER BY id DESC LIMIT 100
            """).param(owner).query((r,i) -> new Entry(r.getString(1), r.getString(2),
                r.getObject(3, LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();
    }
}

@RestController
@Profile("mysql")
class ActivityController {
    private final LetterActivity activity;

    ActivityController(LetterActivity activity) { this.activity = activity; }

    @GetMapping("/api/v1/me/activity")
    List<LetterActivity.Entry> recent(Principal principal) {
        return activity.recent(Long.parseLong(principal.getName()));
    }
}
