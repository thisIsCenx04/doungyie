package dev.doungyie.letters;

import dev.doungyie.audit.LetterActivity;
import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
class DraftService {
    private final JdbcClient db;
    private final PrivateData data;

    private final LetterActivity activity;

    DraftService(JdbcClient db, PrivateData data, LetterActivity activity) {
        this.activity = activity;
        this.db = db;
        this.data = data;
    }

    record Summary(String id, long recipientId, String label, String state, long version, Instant firstOpenedAt) {}
    record Draft(String id, long recipientId, String label, String state, long version, String content,
                 Instant firstOpenedAt, Instant releaseAt, String timezone, List<Attachments.Info> attachments) {}
    record Locked(long internalId, Summary summary) {}

    private Instant utc(ResultSet row, String field) throws SQLException {
        var value = row.getObject(field, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    private Summary summary(ResultSet r, int index) throws SQLException {
        return new Summary(r.getString("public_id"), r.getLong("recipient_id"),
            r.getString("label"), r.getString("state"), r.getLong("version"), utc(r, "first_opened_at"));
    }

    List<Summary> list(long owner, UUID after, int limit) {
        ApiProblem.page(0, limit);
        return db.sql("""
            SELECT public_id, recipient_id, label, state, version, first_opened_at FROM letters
            WHERE owner_id=? AND public_id>? ORDER BY public_id LIMIT ?
            """).params(owner, after == null ? "" : after.toString(), limit).query(this::summary).list();
    }

    private String context(long owner, String id, long version) {
        return "letter:" + owner + ":" + id + ":" + version;
    }

    Draft read(long owner, UUID id) {
        return db.sql("""
            SELECT l.*,c.ciphertext,p.release_at,p.timezone FROM letters l
            JOIN letter_contents c ON c.letter_id=l.id AND c.version=l.version
            LEFT JOIN release_policies p ON p.letter_id=l.id AND p.version=l.version
            WHERE l.owner_id=? AND l.public_id=?
            """).params(owner, id.toString()).query((row, i) -> {
                var s = summary(row, i);
                return new Draft(s.id(), s.recipientId(), s.label(), s.state(), s.version(),
                    data.open(row.getBytes("ciphertext"), context(owner, s.id(), s.version())),
                    s.firstOpenedAt(), utc(row, "release_at"), row.getString("timezone"),
                    Attachments.list(db, row.getLong("id"), s.version()));
            }).optional().orElseThrow(ApiProblem::missing);
    }

    private void recipient(long owner, long id) {
        db.sql("SELECT id FROM recipients WHERE owner_id=? AND id=? FOR SHARE")
            .params(owner, id).query(Long.class).optional().orElseThrow(ApiProblem::missing);
    }

    private void write(long owner, long internal, String id, long version, String content) {
        byte[] ciphertext = data.seal(content, context(owner, id, version));
        db.sql("INSERT INTO letter_contents(letter_id,version,ciphertext,key_ref) VALUES(?,?,?,'v1')")
            .params(internal, version, ciphertext).update();
    }

    @Transactional
    public Draft create(long owner, UUID key, LetterController.Edit edit) {
        // Serialize retries for this owner before checking the unique request ID.
        db.sql("SELECT id FROM users WHERE id=? FOR UPDATE").param(owner).query(Long.class).single();
        var prior = db.sql("SELECT public_id FROM letters WHERE owner_id=? AND request_id=? FOR UPDATE")
            .params(owner, key.toString()).query(String.class).optional();
        if (prior.isPresent()) {
            Draft existing = read(owner, UUID.fromString(prior.get()));
            if (existing.version() != 1 || existing.recipientId() != edit.recipientId()
                || !existing.label().equals(edit.label()) || !existing.content().equals(edit.content()))
                throw ApiProblem.conflict();
            return existing;
        }
        recipient(owner, edit.recipientId());
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO letters(public_id,owner_id,recipient_id,request_id,label) VALUES(?,?,?,?,?)")
            .params(id.toString(), owner, edit.recipientId(), key.toString(), edit.label()).update();
        long internal = db.sql("SELECT id FROM letters WHERE public_id=?").param(id.toString()).query(Long.class).single();
        write(owner, internal, id.toString(), 1, edit.content());
        activity.record(internal, "CREATED");
        return read(owner, id);
    }

    private Locked lock(long owner, UUID id, long expected) {
        var locked = db.sql("SELECT * FROM letters WHERE owner_id=? AND public_id=? FOR UPDATE")
            .params(owner, id.toString()).query((r, i) -> new Locked(r.getLong("id"), summary(r, i)))
            .optional().orElseThrow(ApiProblem::missing);
        if (locked.summary().version() != expected || !"DRAFT".equals(locked.summary().state()))
            throw ApiProblem.conflict();
        return locked;
    }

    @Transactional
    public Draft save(long owner, UUID id, long expected, LetterController.Edit edit) {
        var current = lock(owner, id, expected);
        var previous = current.summary();
        long target = edit.recipientId() == null ? previous.recipientId() : edit.recipientId();
        recipient(owner, target);
        String label = edit.label() == null ? previous.label() : edit.label();
        String text = edit.content() == null ? read(owner, id).content() : edit.content();
        db.sql("""
            UPDATE letters SET recipient_id=?,label=?,version=version+1,updated_at=UTC_TIMESTAMP(6)
            WHERE id=? AND owner_id=?
            """).params(target, label, current.internalId(), owner).update();
        write(owner, current.internalId(), previous.id(), expected + 1, text);
        db.sql("UPDATE letter_attachments SET version=? WHERE letter_id=? AND version=?")
            .params(expected + 1, current.internalId(), expected).update();
        activity.record(current.internalId(), "UPDATED");
        return read(owner, id);
    }

    @Transactional
    public void remove(long owner, UUID id, long expected) {
        long internal = lock(owner, id, expected).internalId();
        activity.record(internal, "DELETED");
        db.sql("""
            INSERT INTO media_cleanup(object_key,due_at)
            SELECT object_key,UTC_TIMESTAMP(6) FROM letter_attachments WHERE letter_id=?
            """).param(internal).update();
        db.sql("DELETE FROM letter_attachments WHERE letter_id=?").param(internal).update();
        db.sql("DELETE FROM letter_contents WHERE letter_id=?").param(internal).update();
        db.sql("DELETE FROM letters WHERE id=? AND owner_id=?").params(internal, owner).update();
    }
}
