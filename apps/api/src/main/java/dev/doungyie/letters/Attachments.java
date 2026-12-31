package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("mysql")
public class Attachments {
    public record Info(String id, String mediaType, int bytes) {}
    private record Stored(long letter, String key, String type, String scanStatus) {}

    private final JdbcClient db;
    private final DraftService drafts;
    private final MediaFiles files;
    private final PrivateData crypto;
    private final MediaStore store;
    private final TransactionTemplate transactions;

    Attachments(JdbcClient db, DraftService drafts, MediaFiles files, PrivateData crypto,
                MediaStore store, TransactionTemplate transactions) {
        this.db = db;
        this.drafts = drafts;
        this.files = files;
        this.crypto = crypto;
        this.store = store;
        this.transactions = transactions;
    }

    public static List<Info> list(JdbcClient db, long letter, long version) {
        return db.sql("""
            SELECT public_id,media_type,bytes FROM letter_attachments
            WHERE letter_id=? AND version=? AND scan_status IN ('CLEAN','SKIPPED_LOCAL') ORDER BY public_id
            """).params(letter,version).query((r,i) -> new Info(r.getString(1),r.getString(2),r.getInt(3))).list();
    }

    long check(long owner, UUID ref, long version, String type, boolean lock) {
        long letter = db.sql("SELECT id FROM letters WHERE public_id=? AND owner_id=?" + (lock ? " FOR UPDATE" : ""))
            .params(ref.toString(),owner).query(Long.class).optional().orElseThrow(ApiProblem::missing);
        if (db.sql("SELECT id FROM letters WHERE id=? AND version=? AND state='DRAFT'")
            .params(letter,version).query(Long.class).optional().isEmpty()) throw ApiProblem.conflict();
        if (type != null) {
            boolean image = type.startsWith("image/");
            int count = db.sql("SELECT COUNT(*) FROM letter_attachments WHERE letter_id=? AND media_type LIKE ?")
                .params(letter,image ? "image/%" : "audio/%").query(Integer.class).single();
            if (count >= (image ? 5 : 1)) throw ApiProblem.conflict();
        }
        return letter;
    }

    DraftService.Draft add(long owner, UUID ref, long version, String type, InputStream stream) {
        long letter = check(owner,ref,version,type,false);
        byte[] bytes = files.prepare(stream,type);
        String id = UUID.randomUUID().toString();
        String key = (store.usesR2() ? "r2/" : "") + "doungyie/" + UUID.randomUUID() + ".enc";
        byte[] encrypted = crypto.sealBytes(bytes,"file:" + letter + ":" + id);
        // Commit cleanup intent before the remote call, including a timeout after a successful upload.
        db.sql("INSERT INTO media_cleanup VALUES(?,UTC_TIMESTAMP(6)+INTERVAL 1 HOUR)").param(key).update();
        store.put(key,encrypted);
        return transactions.execute(status -> {
            check(owner,ref,version,type,true);
            if (db.sql("DELETE FROM media_cleanup WHERE object_key=? AND due_at>UTC_TIMESTAMP(6)")
                .param(key).update() != 1) throw ApiProblem.conflict();
            drafts.save(owner,ref,version,new LetterController.Edit(null,null,null));
            db.sql("""
                INSERT INTO letter_attachments(public_id,letter_id,version,object_key,media_type,bytes,scan_status)
                VALUES(?,?,?,?,?,?,?)
                """).params(id,letter,version+1,key,type,bytes.length,
                    files.skipped() ? "SKIPPED_LOCAL" : "CLEAN").update();
            return drafts.read(owner,ref);
        });
    }

    DraftService.Draft remove(long owner, UUID ref, long version, UUID file) {
        return transactions.execute(status -> {
            long letter = check(owner,ref,version,null,true);
            var stored = find(letter,version,file);
            db.sql("INSERT INTO media_cleanup VALUES(?,UTC_TIMESTAMP(6))").param(stored.key()).update();
            db.sql("DELETE FROM letter_attachments WHERE letter_id=? AND public_id=?")
                .params(letter,file.toString()).update();
            return drafts.save(owner,ref,version,new LetterController.Edit(null,null,null));
        });
    }

    private Stored find(long letter, long version, UUID file) {
        return db.sql("""
            SELECT object_key,media_type,scan_status FROM letter_attachments
            WHERE letter_id=? AND version=? AND public_id=? AND scan_status IN ('CLEAN','SKIPPED_LOCAL')
            """).params(letter,version,file.toString()).query((r,i) -> new Stored(letter,r.getString(1),r.getString(2),r.getString(3)))
            .optional().orElseThrow(ApiProblem::missing);
    }

    public ResponseEntity<byte[]> download(long letter, long version, UUID file) {
        var stored = find(letter,version,file);
        byte[] bytes = crypto.openBytes(store.get(stored.key()),"file:" + letter + ":" + file);
        if ("SKIPPED_LOCAL".equals(stored.scanStatus())) files.scanPreviouslySkipped(bytes);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .contentType(MediaType.parseMediaType(stored.type())).body(bytes);
    }

    ResponseEntity<byte[]> ownerFile(long owner, UUID ref, UUID file) {
        var letter = db.sql("SELECT id,version FROM letters WHERE owner_id=? AND public_id=?")
            .params(owner,ref.toString()).query((r,i) -> new long[]{r.getLong(1),r.getLong(2)})
            .optional().orElseThrow(ApiProblem::missing);
        return download(letter[0],letter[1],file);
    }
}
