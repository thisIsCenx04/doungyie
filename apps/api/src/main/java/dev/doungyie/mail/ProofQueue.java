package dev.doungyie.mail;

import dev.doungyie.access.OtpMail;
import dev.doungyie.identity.IdentityMail;
import dev.doungyie.shared.PrivateData;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
@Profile("mysql & (smtp | gmail)")
public class ProofQueue implements IdentityMail, OtpMail {
    private final JdbcClient db;
    private final PrivateData data;

    public ProofQueue(JdbcClient db, PrivateData data) { this.db=db; this.data=data; }

    public void send(String email, String purpose, String token) {
        String id=UUID.randomUUID().toString();
        byte[] hash;
        try {
            hash=MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        db.sql("""
            INSERT INTO proof_delivery(id,token_hash,payload,next_attempt,expires_at)
            SELECT ?,token_hash,?,UTC_TIMESTAMP(6),expires_at FROM account_tokens
            WHERE token_hash=? AND purpose=?
            """).params(id,data.seal(token,"proof:"+id),hash,purpose).update();
    }

    public void send(String email, String pin, UUID challenge) {
        String id=challenge.toString();
        db.sql("""
            INSERT INTO proof_delivery(id,challenge_id,payload,next_attempt,expires_at)
            SELECT ?,id,?,UTC_TIMESTAMP(6),expires_at FROM access_challenges WHERE id=?
            """).params(id,data.seal(pin,"proof:"+id),id).update();
    }
}
