package dev.doungyie.access;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
public class AccessChecks {
    private final JdbcClient db;
    private final Clock clock;
    private final PrivateData data;
    private final OtpMail mail;
    private final SecureRandom random = new SecureRandom();
    private final String salt = UUID.randomUUID().toString();

    public AccessChecks(JdbcClient db, Clock clock, PrivateData data, OtpMail mail) {
        this.db = db;
        this.clock = clock;
        this.data = data;
        this.mail = mail;
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private ApiProblem limited() { return new ApiProblem(429, "RATE_LIMITED"); }

    private record Policy(long letter, long version, String method, String address, String hash) {}

    @Transactional
    public String start(String ref, String source) {
        var policy = db.sql("""
            SELECT l.id,l.version,a.method,r.owner_id,r.contact_ref,r.encrypted_contact,a.code_hash
            FROM letters l JOIN letter_access a ON l.id=a.letter_id AND l.version=a.version
            JOIN recipients r ON r.id=l.recipient_id AND r.owner_id=l.owner_id
            WHERE l.public_id=? AND l.state='RELEASED' FOR UPDATE
            """).param(ref).query((r, i) -> new Policy(r.getLong(1), r.getLong(2), r.getString(3),
                data.open(r.getBytes(6), "contact:" + r.getLong(4) + ":" + r.getString(5)), r.getString(7)))
            .optional().orElseThrow(ApiProblem::missing);
        boolean otp = policy.method().equals("OTP");
        if (!otp && policy.hash() == null) throw ApiProblem.missing();
        var time = now();
        String destination = salt + policy.address().toLowerCase(Locale.ROOT);
        if (db.sql("""
            SELECT COUNT(*) FROM access_challenges WHERE created_at>?
            AND (source_bucket=UNHEX(SHA2(?,256)) OR letter_id=? OR destination=UNHEX(SHA2(?,256)))
            """).params(time.minusMinutes(15), salt + source, policy.letter(), destination)
            .query(Integer.class).single() >= 10) throw limited();
        if (otp) {
            if (db.sql("""
                SELECT COUNT(*) FROM access_challenges WHERE created_at>?
                AND (letter_id=? OR destination=UNHEX(SHA2(?,256)))
                """).params(time.minusSeconds(60), policy.letter(), destination)
                .query(Integer.class).single() > 0) throw limited();
            db.sql("UPDATE access_challenges SET consumed=TRUE,verifier=NULL WHERE letter_id=? AND consumed=FALSE")
                .param(policy.letter()).update();
        }
        String id = UUID.randomUUID().toString();
        String pin = otp ? String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)) : null;
        db.sql("""
            INSERT INTO access_challenges(id,letter_id,version,verifier,created_at,expires_at,destination,source_bucket)
            VALUES(?,?,?,?,?,?,UNHEX(SHA2(?,256)),UNHEX(SHA2(?,256)))
            """).params(id, policy.letter(), policy.version(), otp ? Answers.hash(pin) : null,
                time, time.plusMinutes(5), otp ? destination : null, salt + source).update();
        if (otp) mail.send(policy.address(), pin, UUID.fromString(id));
        return id;
    }

    public record Grant(long letter, long version) {}
    private record Check(Grant grant, String ref, boolean verified, String method, String hash,
                         byte[] prompt, boolean ignoreCase, boolean ignoreAccents) {}

    private Check lock(String challenge, String source) {
        var row = db.sql("""
            SELECT c.letter_id,c.version,l.public_id,c.verified,a.method,
                   IF(a.method='OTP',c.verifier,a.code_hash),a.encrypted_prompt,a.ignore_case,a.ignore_accents
            FROM access_challenges c JOIN letters l ON l.id=c.letter_id AND l.version=c.version
            JOIN letter_access a ON a.letter_id=c.letter_id AND a.version=c.version
            WHERE c.id=? AND l.state='RELEASED' AND c.consumed=FALSE AND c.expires_at>? FOR UPDATE
            """).params(challenge, now()).query((r, i) -> new Check(new Grant(r.getLong(1), r.getLong(2)),
                r.getString(3), r.getBoolean(4), r.getString(5), r.getString(6), r.getBytes(7),
                r.getBoolean(8), r.getBoolean(9))).optional().orElse(null);
        if (row != null && db.sql("""
            SELECT COUNT(*) FROM access_attempts WHERE occurred_at>?
            AND (challenge_id=? OR source_bucket=UNHEX(SHA2(?,256)))
            """).params(now().minusMinutes(15), challenge, salt + source).query(Integer.class).single() >= 5)
            throw limited();
        return row;
    }

    private void failure(String challenge, String source) {
        db.sql("INSERT INTO access_attempts(challenge_id,source_bucket,occurred_at) VALUES(?,UNHEX(SHA2(?,256)),?)")
            .params(challenge, salt + source, now()).update();
    }

    @Transactional
    public String verify(String challenge, String proof, String source) {
        Check check = lock(challenge, source);
        if (check == null || check.verified()) return null;
        if (!Answers.matches(proof, check.hash())) {
            failure(challenge, source);
            return null;
        }
        db.sql("UPDATE access_challenges SET verified=TRUE,verifier=NULL WHERE id=?").param(challenge).update();
        return data.open(check.prompt(), "prompt:" + check.ref() + ":" + check.grant().version());
    }

    @Transactional
    public Grant answer(String challenge, String raw, String source) {
        Check check = lock(challenge, source);
        if (check == null || !check.verified()) return null;
        String answer = Answers.normalize(raw, check.ignoreCase(), check.ignoreAccents());
        Grant grant = check.grant();
        var hashes = db.sql("SELECT answer_hash FROM security_answers WHERE letter_id=? AND version=?")
            .params(grant.letter(), grant.version()).query(String.class).list();
        if (hashes.stream().noneMatch(hash -> Answers.matches(answer, hash))) {
            failure(challenge, source);
            return null;
        }
        if (check.method().equals("CODE")) {
            if (db.sql("UPDATE letter_access SET code_hash=NULL WHERE letter_id=? AND version=? AND code_hash IS NOT NULL")
                .params(grant.letter(), grant.version()).update() != 1) return null;
        }
        db.sql("UPDATE access_challenges SET consumed=TRUE WHERE id=?").param(challenge).update();
        return grant;
    }
}
