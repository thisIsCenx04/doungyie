package dev.doungyie.profiles;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("mysql")
class ProfileService {
    private final JdbcClient db;
    private final PrivateData data;

    ProfileService(JdbcClient db, PrivateData data) {
        this.db = db;
        this.data = data;
    }

    record View(String publicCode, String displayName, boolean lookupOptIn) {}
    record Recipient(long id, String alias, String email) {}

    View view(long owner) {
        return db.sql("""
            SELECT public_code,display_name,lookup_opt_in FROM user_settings
            LEFT JOIN user_profiles USING(user_id) WHERE user_id=?
            """).param(owner).query((r, i) -> new View(r.getString(1), r.getString(2), r.getBoolean(3)))
            .optional().orElseThrow(ApiProblem::missing);
    }

    @Transactional
    public View edit(long owner, ProfileController.Edit edit) {
        if (edit.displayName() == null && edit.lookupOptIn() == null) throw ApiProblem.invalid();
        db.sql("SELECT user_id FROM user_settings WHERE user_id=? FOR UPDATE")
            .param(owner).query(Long.class).optional().orElseThrow(ApiProblem::missing);
        if (edit.displayName() != null) {
            if (edit.displayName().isBlank()) throw ApiProblem.invalid();
            if (view(owner).publicCode() == null) {
                db.sql("INSERT INTO user_profiles(user_id,public_code,display_name) VALUES(?,?,?)")
                    .params(owner, UUID.randomUUID().toString(), edit.displayName().strip()).update();
            } else {
                db.sql("UPDATE user_profiles SET display_name=? WHERE user_id=?")
                    .params(edit.displayName().strip(), owner).update();
            }
        }
        if (edit.lookupOptIn() != null) {
            if (edit.lookupOptIn() && view(owner).publicCode() == null) throw ApiProblem.invalid();
            db.sql("UPDATE user_settings SET lookup_opt_in=? WHERE user_id=?").params(edit.lookupOptIn(), owner).update();
        }
        return view(owner);
    }

    private String context(long owner, String ref) { return "contact:" + owner + ":" + ref; }

    private Recipient read(ResultSet row, long owner) throws SQLException {
        return new Recipient(row.getLong("id"), row.getString("alias"),
            data.open(row.getBytes("encrypted_contact"), context(owner, row.getString("contact_ref"))));
    }

    List<Recipient> list(long owner, long after, int limit) {
        ApiProblem.page(after, limit);
        return db.sql("SELECT * FROM recipients WHERE owner_id=? AND id>? ORDER BY id LIMIT ?")
            .params(owner, after, limit).query((row, i) -> read(row, owner)).list();
    }

    @Transactional
    public Recipient create(long owner, ProfileController.Contact contact) {
        if (contact.alias() == null || contact.email() == null || contact.alias().isBlank()
            || contact.email().isBlank()) throw ApiProblem.invalid();
        String ref = UUID.randomUUID().toString();
        db.sql("INSERT INTO recipients(owner_id,alias,contact_ref,encrypted_contact) VALUES(?,?,?,?)")
            .params(owner, contact.alias().strip(), ref, data.seal(contact.email(), context(owner, ref))).update();
        return db.sql("SELECT * FROM recipients WHERE owner_id=? AND contact_ref=?")
            .params(owner, ref).query((row, i) -> read(row, owner)).single();
    }

    @Transactional
    public Recipient update(long owner, long id, ProfileController.Contact contact) {
        if (contact.alias() == null && contact.email() == null) throw ApiProblem.invalid();
        String ref = db.sql("SELECT contact_ref FROM recipients WHERE owner_id=? AND id=? FOR UPDATE")
            .params(owner, id).query(String.class).optional().orElseThrow(ApiProblem::missing);
        if (contact.alias() != null) {
            if (contact.alias().isBlank()) throw ApiProblem.invalid();
            db.sql("UPDATE recipients SET alias=? WHERE owner_id=? AND id=?")
                .params(contact.alias().strip(), owner, id).update();
        }
        if (contact.email() != null) {
            if (db.sql("SELECT id FROM letters WHERE owner_id=? AND recipient_id=? LIMIT 1 FOR SHARE")
                .params(owner, id).query(Long.class).optional().isPresent()) throw ApiProblem.conflict();
            if (contact.email().isBlank()) throw ApiProblem.invalid();
            db.sql("UPDATE recipients SET encrypted_contact=? WHERE owner_id=? AND id=?")
                .params(data.seal(contact.email(), context(owner, ref)), owner, id).update();
        }
        return db.sql("SELECT * FROM recipients WHERE owner_id=? AND id=?")
            .params(owner, id).query((row, i) -> read(row, owner)).single();
    }

    @Transactional
    public void delete(long owner, long id) {
        try {
            if (db.sql("DELETE FROM recipients WHERE owner_id=? AND id=?").params(owner, id).update() == 0)
                throw ApiProblem.missing();
        } catch (DataIntegrityViolationException referenced) {
            throw ApiProblem.conflict();
        }
    }
}
