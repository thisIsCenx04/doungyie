package dev.doungyie.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
class IdentityService {
    static class InvalidProof extends RuntimeException {}
    static class InvalidLogin extends RuntimeException {}

    private final SecureRandom random = new SecureRandom();
    private final JdbcClient db;
    private final Clock clock;
    private final PasswordEncoder encoder;
    private final IdentityMail mail;
    private final String dummy;

    IdentityService(JdbcClient db, Clock clock, PasswordEncoder encoder, IdentityMail mail) {
        this.db = db;
        this.clock = clock;
        this.encoder = encoder;
        this.mail = mail;
        dummy = encoder.encode(UUID.randomUUID().toString());
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String issue(long user, String purpose, int seconds) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.sql("INSERT INTO account_tokens(token_hash,user_id,purpose,expires_at) VALUES (?,?,?,?)")
            .params(digest(token), user, purpose, now().plusSeconds(seconds)).update();
        return token;
    }

    @Transactional
    public void request(String address, boolean reset) {
        String email = address.toLowerCase(Locale.ROOT);
        String purpose = reset ? "RESET" : "VERIFY";
        var existing = db.sql("""
            SELECT user_id FROM account_credentials c JOIN users u ON u.id=c.user_id
            WHERE email=? AND u.status=? FOR UPDATE
            """).params(email, reset ? "ACTIVE" : "PENDING").query(Long.class).optional();
        long id;
        if (existing.isPresent()) {
            id = existing.get();
        } else {
            if (reset || db.sql("SELECT user_id FROM account_credentials WHERE email=?")
                .param(email).query(Long.class).optional().isPresent()) return;
            String subject = UUID.randomUUID().toString();
            db.sql("INSERT INTO users(identity_subject) VALUES (?)").param(subject).update();
            id = db.sql("SELECT id FROM users WHERE identity_subject=?").param(subject).query(Long.class).single();
            db.sql("INSERT INTO account_credentials(user_id,email) VALUES (?,?)").params(id, email).update();
            db.sql("INSERT INTO user_settings(user_id) VALUES (?)").param(id).update();
        }
        // A repeated request within the first minute must not invalidate the email just issued.
        if (db.sql("SELECT 1 FROM account_tokens WHERE user_id=? AND purpose=? AND expires_at>? LIMIT 1")
            .params(id, purpose, now().plusSeconds(840)).query(Integer.class).optional().isPresent()) return;
        db.sql("DELETE FROM account_tokens WHERE user_id=? AND purpose=?").params(id, purpose).update();
        mail.send(email, purpose, issue(id, purpose, 900));
    }

    @Transactional
    public void setPassword(String token, String password, boolean reset) {
        long user = db.sql("""
            SELECT t.user_id FROM account_tokens t JOIN users u ON t.user_id=u.id
            WHERE t.token_hash=? AND t.purpose=? AND t.expires_at>? AND u.status=? FOR UPDATE
            """).params(digest(token), reset ? "RESET" : "VERIFY", now(), reset ? "ACTIVE" : "PENDING")
            .query(Long.class).optional().orElseThrow(InvalidProof::new);
        db.sql("UPDATE account_credentials SET password_hash=? WHERE user_id=?")
            .params(encoder.encode(password), user).update();
        if (!reset) {
            db.sql("UPDATE users SET email_verified_at=?, status='ACTIVE' WHERE id=?")
                .params(now(), user).update();
        }
        db.sql("DELETE FROM account_tokens WHERE user_id=?").param(user).update();
    }

    record Account(long id, String passwordHash) {}

    @Transactional
    public String login(String email, String password) {
        var account = db.sql("""
            SELECT id,password_hash FROM users JOIN account_credentials ON users.id=user_id
            WHERE email=? AND status='ACTIVE' AND email_verified_at IS NOT NULL FOR UPDATE
            """).param(email.toLowerCase(Locale.ROOT))
            .query((row, i) -> new Account(row.getLong(1), row.getString(2))).optional();
        if (!encoder.matches(password, account.map(Account::passwordHash).orElse(dummy)) || account.isEmpty()) {
            throw new InvalidLogin();
        }
        return issue(account.get().id(), "SESSION", 3600);
    }

    record Session(long id, boolean support) {}

    Optional<Session> authenticate(String token) {
        return db.sql("""
            SELECT u.id, o.user_id IS NOT NULL FROM account_tokens t JOIN users u ON t.user_id=u.id
            LEFT JOIN support_operators o ON o.user_id=u.id
            WHERE t.token_hash=? AND t.purpose='SESSION' AND t.expires_at>?
            AND u.status='ACTIVE' AND u.email_verified_at IS NOT NULL
            """).params(digest(token), now()).query((r,i) -> new Session(r.getLong(1),r.getBoolean(2))).optional();
    }

    void logout(String token) {
        db.sql("DELETE FROM account_tokens WHERE token_hash=? AND purpose='SESSION'").param(digest(token)).update();
    }
}
