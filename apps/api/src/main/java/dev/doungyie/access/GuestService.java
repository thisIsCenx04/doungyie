package dev.doungyie.access;

import dev.doungyie.audit.LetterActivity;
import dev.doungyie.letters.Attachments;
import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
public class GuestService {
    private final JdbcClient db;
    private final AccessChecks access;
    private final Clock clock;
    private final PrivateData data;
    private final SecureRandom random = new SecureRandom();

    private final LetterActivity activity;

    GuestService(JdbcClient db, AccessChecks access, Clock clock, PrivateData data, LetterActivity activity) {
        this.activity = activity;
        this.db = db;
        this.access = access;
        this.clock = clock;
        this.data = data;
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }

    private byte[] digest(String token) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    record Label(String ref, String label, String state) {}
    record Directory(String displayName, List<Label> letters) {}
    record Reading(String label, String content, List<Attachments.Info> attachments) {}

    @Transactional(readOnly=true)
    public Directory lookup(UUID code) {
        record Sender(long id, String name) {}
        var sender = db.sql("""
            SELECT p.user_id,p.display_name FROM user_profiles p JOIN user_settings s USING(user_id)
            JOIN users u ON u.id=p.user_id WHERE p.public_code=? AND s.lookup_opt_in=TRUE AND u.status='ACTIVE'
            """).param(code.toString()).query((r,i) -> new Sender(r.getLong(1), r.getString(2)))
            .optional().orElseThrow(ApiProblem::missing);
        var labels = db.sql("""
            SELECT public_id,label FROM letters WHERE owner_id=? AND visibility='PUBLIC'
            AND state='RELEASED' ORDER BY id
            """).param(sender.id()).query((r,i) -> new Label(r.getString(1), r.getString(2), "LOCKED")).list();
        return new Directory(sender.name(), labels);
    }

    @Transactional
    public String answer(String id, String answer, String source) {
        var grant = access.answer(id, answer, source);
        if (grant == null) return null; // Commit failed-attempt counters before returning the generic error.
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var time = now();
        db.sql("""
            INSERT INTO access_sessions(token_hash,letter_id,version,last_used_at,expires_at)
            VALUES(?,?,?,?,?)
            """).params(digest(token), grant.letter(), grant.version(), time, time.plusHours(1)).update();
        return token;
    }

    private ApiProblem expired() { return new ApiProblem(401, "UNAUTHORIZED"); }

    public AccessChecks.Grant fileGrant(String token) {
        if (token == null || !token.matches("[a-zA-Z0-9_-]{43}")) throw expired();
        var time = now();
        return db.sql("""
            SELECT s.letter_id,s.version FROM access_sessions s
            JOIN letters l ON l.id=s.letter_id AND l.version=s.version
            WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>?
            AND s.last_used_at>? AND l.state='RELEASED'
            """).params(digest(token),time,time.minusMinutes(15))
            .query((row,i) -> new AccessChecks.Grant(row.getLong(1),row.getLong(2)))
            .optional().orElseThrow(this::expired);
    }

    @Transactional
    public Reading read(String token) {
        if (token == null || !token.matches("[a-zA-Z0-9_-]{43}")) throw expired();
        record Entry(long id, String label, String context, byte[] ciphertext, long version) {}
        var time = now();
        var entry = db.sql("""
            SELECT l.id,l.label,l.owner_id,l.public_id,l.version,c.ciphertext FROM access_sessions s
            JOIN letters l ON l.id=s.letter_id AND l.version=s.version
            JOIN letter_contents c ON c.letter_id=s.letter_id AND c.version=s.version
            WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>?
            AND s.last_used_at>? AND l.state='RELEASED' FOR UPDATE
            """).params(digest(token), time, time.minusMinutes(15)).query((r,i) -> new Entry(r.getLong(1), r.getString(2),
                "letter:" + r.getLong(3) + ":" + r.getString(4) + ":" + r.getLong(5), r.getBytes(6), r.getLong(5)))
            .optional().orElseThrow(this::expired);
        String text = data.open(entry.ciphertext(), entry.context());
        db.sql("UPDATE access_sessions SET last_used_at=? WHERE token_hash=?")
            .params(time, digest(token)).update();
        if (db.sql("UPDATE letters SET first_opened_at=? WHERE id=? AND first_opened_at IS NULL")
            .params(time, entry.id()).update() == 1) activity.record(entry.id(), "OPENED");
        return new Reading(entry.label(), text, Attachments.list(db,entry.id(),entry.version()));
    }

    void close(String token) {
        if (token == null) throw expired();
        db.sql("UPDATE access_sessions SET revoked_at=? WHERE token_hash=? AND revoked_at IS NULL")
            .params(now(), digest(token)).update();
    }
}
