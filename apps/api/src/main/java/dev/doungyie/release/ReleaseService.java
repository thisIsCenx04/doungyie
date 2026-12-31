package dev.doungyie.release;

import dev.doungyie.audit.LetterActivity;
import dev.doungyie.shared.ApiProblem;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
public class ReleaseService {
    record Result(String state, long version) {}
    private record Letter(long id, long version, String state, String visibility) {}

    private final JdbcClient db;
    private final Clock clock;

    private final LetterActivity activity;
    private final boolean notifyByEmail;

    public ReleaseService(JdbcClient db, Clock clock, LetterActivity activity,
                          org.springframework.core.env.Environment environment) {
        this.notifyByEmail = environment.matchesProfiles("smtp","gmail");
        this.activity = activity;
        this.db = db;
        this.clock = clock;
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }

    private Letter lock(long owner, UUID ref, String tag) {
        var letter = db.sql("""
            SELECT l.id,l.version,l.state,l.visibility FROM letters l JOIN users u ON l.owner_id=u.id
            WHERE l.public_id=? AND l.owner_id=? AND u.email_verified_at IS NOT NULL AND u.status='ACTIVE'
            FOR UPDATE
            """).params(ref.toString(), owner)
            .query((r, i) -> new Letter(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4)))
            .optional().orElseThrow(ApiProblem::missing);
        if (!tag.equals("\"" + letter.version() + "\"")) throw ApiProblem.conflict();
        return letter;
    }

    @Transactional
    public Result publish(long owner, UUID ref, String tag, UUID key, ReleaseController.Request request) {
        var l = lock(owner, ref, tag);
        LocalDateTime due = request.releaseAt() == null ? null :
            LocalDateTime.ofInstant(request.releaseAt(), ZoneOffset.UTC);
        if (!"DRAFT".equals(l.state())) {
            boolean same = l.visibility().equals(request.visibility().name()) && db.sql("""
                SELECT COUNT(*) FROM release_policies WHERE letter_id=? AND publish_key=?
                AND release_at <=> ? AND timezone <=> ?
                """).params(l.id(), key.toString(), due, request.timezone()).query(Integer.class).single() == 1;
            if (!same) throw ApiProblem.conflict();
            return new Result(l.state(), l.version());
        }
        if (due != null && !due.isAfter(now())) throw ApiProblem.invalid();
        if (db.sql("SELECT letter_id FROM letter_access WHERE letter_id=? AND version=?")
            .params(l.id(), l.version()).query(Long.class).optional().isEmpty()) throw ApiProblem.conflict();
        db.sql("INSERT INTO release_policies(letter_id,version,publish_key,release_at,timezone) VALUES(?,?,?,?,?)")
            .params(l.id(), l.version(), key.toString(), due, request.timezone()).update();
        db.sql("UPDATE letters SET visibility=?,state='ARMED',updated_at=? WHERE id=?")
            .params(request.visibility().name(), now(), l.id()).update();
        if (due == null) release(l.id(), l.version());
        else activity.record(l.id(), "ARMED");
        return new Result(due == null ? "RELEASED" : "ARMED", l.version());
    }

    private void release(long id, long version) {
        if (db.sql("UPDATE letters SET state='RELEASED',updated_at=? WHERE id=? AND version=? AND state='ARMED'")
            .params(now(), id, version).update() != 1) throw ApiProblem.conflict();
        db.sql("""
            INSERT INTO notification_outbox(letter_id,version,event_type,channel,created_at,next_attempt)
            VALUES(?,?,'RELEASED','EMAIL',?,?)
            """).params(id, version, now(), notifyByEmail ? now() : null).update();
        activity.record(id, "RELEASED");
    }

    @Transactional
    public int releaseDue() {
        var due = db.sql("""
            SELECT l.id,l.version FROM release_policies p JOIN letters l ON l.id=p.letter_id AND l.version=p.version
            JOIN users u ON u.id=l.owner_id
            WHERE l.state='ARMED' AND p.release_at<=? AND u.status='ACTIVE' AND u.email_verified_at IS NOT NULL
            ORDER BY p.release_at,l.id LIMIT 50 FOR UPDATE SKIP LOCKED
            """).param(now()).query((r, i) -> new long[]{r.getLong(1), r.getLong(2)}).list();
        for (var row : due) release(row[0], row[1]);
        return due.size();
    }

    @Transactional
    public Result revoke(long owner, UUID ref, String tag, UUID key) {
        var l = lock(owner, ref, tag);
        if ("REVOKED".equals(l.state())) {
            if (db.sql("SELECT letter_id FROM release_policies WHERE letter_id=? AND revoke_key=?")
                .params(l.id(), key.toString()).query(Long.class).optional().isEmpty()) throw ApiProblem.conflict();
            return new Result(l.state(), l.version());
        }
        if (!"ARMED".equals(l.state()) && !"RELEASED".equals(l.state()) && !"PAUSED".equals(l.state())) throw ApiProblem.conflict();
        db.sql("UPDATE letters SET state='REVOKED',updated_at=? WHERE id=?").params(now(), l.id()).update();
        db.sql("UPDATE release_policies SET revoke_key=? WHERE letter_id=?").params(key.toString(), l.id()).update();
        stopDelivery(l.id());
        activity.record(l.id(), "REVOKED");
        return new Result("REVOKED", l.version());
    }

    public void stopDelivery(long letter) {
        db.sql("UPDATE notification_outbox SET status='CANCELLED' WHERE letter_id=? AND status IN ('PENDING','SENDING')")
            .param(letter).update();
        db.sql("UPDATE access_challenges SET consumed=TRUE,verifier=NULL WHERE letter_id=?").param(letter).update();
        db.sql("UPDATE access_sessions SET revoked_at=? WHERE letter_id=? AND revoked_at IS NULL")
            .params(now(), letter).update();
    }
}
