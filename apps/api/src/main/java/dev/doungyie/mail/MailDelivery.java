package dev.doungyie.mail;

import dev.doungyie.shared.PrivateData;
import java.net.URI;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("mysql & (smtp | gmail)")
@EnableScheduling
public class MailDelivery {
    private final JdbcClient db;
    private final PrivateData crypto;
    private final DeliveryClient client;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String web;

    public MailDelivery(JdbcClient db, PrivateData crypto, DeliveryClient client, TransactionTemplate tx, Clock clock,
                        @Value("${DY_WEB_ORIGIN}") String web) {
        this.db=db;
        this.crypto=crypto;
        this.client=client;
        this.tx=tx;
        this.clock=clock;
        URI origin=URI.create(web);
        if (origin.getHost()==null || origin.getUserInfo()!=null || origin.getQuery()!=null ||
            origin.getFragment()!=null || !origin.getPath().isEmpty() ||
            !("https".equals(origin.getScheme()) || web.matches("http://(127[.]0[.]0[.]1|localhost):[0-9]+")))
            throw new IllegalArgumentException("Invalid web origin");
        this.web=web;
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }

    @Scheduled(fixedDelay=2000)
    public void run() {
        db.sql("DELETE FROM proof_delivery WHERE expires_at<=? LIMIT 100").param(now()).update();
        deliverProof();
        deliverNotice();
    }

    // Reserve before SMTP. If the process dies after DATA, never resend an ambiguous delivery automatically.
    public void deliverNotice() {
        Long id=tx.execute(s->{
            var next=db.sql("""
                SELECT letter_id FROM notification_outbox WHERE status='PENDING' AND next_attempt<=?
                AND event_type='RELEASED' AND channel='EMAIL' ORDER BY next_attempt LIMIT 1 FOR UPDATE SKIP LOCKED
                """).param(now()).query(Long.class).optional();
            next.ifPresent(letter->db.sql("""
                UPDATE notification_outbox SET status='SENDING',attempts=attempts+1
                WHERE letter_id=? AND status='PENDING' AND event_type='RELEASED' AND channel='EMAIL'
                """).param(letter).update());
            return next.orElse(null);
        });
        if (id==null) return;
        tx.executeWithoutResult(s->{
            record Notice(String ref, long owner, String contact, byte[] email, int attempts) {}
            var notice=db.sql("""
                SELECT l.public_id,l.owner_id,r.contact_ref,r.encrypted_contact,n.attempts FROM letters l
                JOIN recipients r ON r.id=l.recipient_id AND r.owner_id=l.owner_id
                JOIN notification_outbox n ON n.letter_id=l.id AND n.version=l.version
                JOIN users u ON u.id=l.owner_id
                WHERE l.id=? AND l.state='RELEASED' AND n.status='SENDING' AND u.status='ACTIVE'
                AND n.event_type='RELEASED' AND n.channel='EMAIL' FOR UPDATE
                """).param(id).query((r,i)->new Notice(r.getString(1),r.getLong(2),r.getString(3),
                    r.getBytes(4),r.getInt(5))).optional();
            String status="CANCELLED";
            int attempt=1;
            if (notice.isPresent()) {
                var item=notice.get();
                attempt=item.attempts();
                String to=crypto.open(item.email(),"contact:"+item.owner()+":"+item.contact());
                var result=client.send("letter-"+item.ref(),to,"Bạn có một lời nhắn trên DoungYie",
                    "Mở liên kết để xác thực và đọc thư: "+web+"/#letter="+item.ref()+
                    "\nNếu bạn không mong đợi thư này, hãy bỏ qua email.");
                status=result==MailClient.Result.RETRY ? (attempt<5?"PENDING":"FAILED") : result.name();
            }
            db.sql("""
                UPDATE notification_outbox SET status=?,next_attempt=? WHERE letter_id=? AND status='SENDING'
                AND event_type='RELEASED' AND channel='EMAIL'
                """).params(status,now().plusSeconds(15L<<Math.min(5,attempt)),id).update();
        });
    }

    public void deliverProof() {
        String id=tx.execute(s->{
            var next=db.sql("""
                SELECT id FROM proof_delivery WHERE next_attempt<=? AND expires_at>?
                ORDER BY next_attempt LIMIT 1 FOR UPDATE SKIP LOCKED
                """).params(now(),now()).query(String.class).optional();
            next.ifPresent(key->db.sql("UPDATE proof_delivery SET next_attempt=expires_at,attempts=attempts+1 WHERE id=?")
                .param(key).update());
            return next.orElse(null);
        });
        if (id==null) return;
        tx.executeWithoutResult(s->{
            record Proof(String purpose,String email,byte[] payload,int attempt) {}
            var item=db.sql("""
                SELECT t.purpose,a.email,q.payload,q.attempts FROM proof_delivery q
                JOIN account_tokens t ON t.token_hash=q.token_hash JOIN account_credentials a ON a.user_id=t.user_id
                WHERE q.id=? AND t.expires_at>? AND t.purpose IN ('VERIFY','RESET') FOR UPDATE
                """).params(id,now()).query((r,i)->new Proof(r.getString(1),r.getString(2),r.getBytes(3),r.getInt(4)))
                .optional().orElseGet(()->db.sql("""
                    SELECT r.owner_id,r.contact_ref,r.encrypted_contact,q.payload,q.attempts FROM proof_delivery q
                    JOIN access_challenges c ON c.id=q.challenge_id JOIN letters l ON l.id=c.letter_id AND l.version=c.version
                    JOIN recipients r ON r.id=l.recipient_id AND r.owner_id=l.owner_id
                    WHERE q.id=? AND c.expires_at>? AND c.consumed=FALSE AND c.verified=FALSE AND l.state='RELEASED'
                    FOR UPDATE
                    """).params(id,now()).query((r,i)->new Proof("OTP",crypto.open(r.getBytes(3),
                        "contact:"+r.getLong(1)+":"+r.getString(2)),r.getBytes(4),r.getInt(5))).optional().orElse(null));
            if (item!=null) {
                String title=switch(item.purpose()) {
                    case "VERIFY" -> "Xác minh tài khoản";
                    case "RESET" -> "Đặt lại mật khẩu";
                    default -> "Xác thực để mở thư";
                };
                String pin=crypto.open(item.payload(),"proof:"+id);
                var result=client.send("proof-"+id,item.email(),title+" · DoungYie",
                    "Mã của bạn: "+pin+"\nCó hiệu lực "+(item.purpose().equals("OTP")?"5":"15")+
                    " phút từ lúc yêu cầu. Không chia sẻ mã này với bất kỳ ai.");
                if (result==MailClient.Result.RETRY && item.attempt()<4) {
                    db.sql("UPDATE proof_delivery SET next_attempt=? WHERE id=?")
                        .params(now().plusSeconds(5L<<item.attempt()),id).update();
                    return;
                }
            }
            db.sql("DELETE FROM proof_delivery WHERE id=?").param(id).update();
        });
    }
}
