package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.*;
import java.security.Principal;
import java.util.UUID;
import java.util.zip.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

@Service
@Profile("mysql")
class AccountData {
    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final DraftService drafts;
    private final Attachments attachments;
    private final PrivateData crypto;
    private final ObjectMapper json;

    AccountData(JdbcClient db, PasswordEncoder passwords, DraftService drafts, Attachments attachments,
                PrivateData crypto, ObjectMapper json) {
        this.db=db;
        this.passwords=passwords;
        this.drafts=drafts;
        this.attachments=attachments;
        this.crypto=crypto;
        this.json=json;
    }

    private void verify(long owner,String password,boolean lock) {
        var hash=db.sql("""
            SELECT c.password_hash FROM users u JOIN account_credentials c ON c.user_id=u.id
            WHERE u.id=? AND u.status='ACTIVE' AND u.email_verified_at IS NOT NULL
            """+(lock?" FOR UPDATE":"")).param(owner).query(String.class).optional().orElseThrow(ApiProblem::missing);
        if (!passwords.matches(password,hash)) throw new ApiProblem(403,"PASSWORD_REQUIRED");
    }

    @Transactional
    public void erase(long owner,String password) {
        verify(owner,password,true);
        if (db.sql("SELECT id FROM delivery_reports WHERE paused_by=? LIMIT 1")
                .param(owner).query(String.class).optional().isPresent()) throw ApiProblem.conflict();
        db.sql("DELETE FROM account_tokens WHERE user_id=?").param(owner).update();
        db.sql("SELECT id FROM letters WHERE owner_id=? FOR UPDATE").param(owner).query(Long.class).list();
        db.sql("""
            INSERT INTO media_cleanup(object_key,due_at)
            SELECT a.object_key,UTC_TIMESTAMP(6) FROM letter_attachments a JOIN letters l ON a.letter_id=l.id
            WHERE l.owner_id=?
            """).param(owner).update();
        db.sql("""
            DELETE a FROM access_attempts a JOIN access_challenges c ON a.challenge_id=c.id
            JOIN letters l ON l.id=c.letter_id WHERE l.owner_id=?
            """).param(owner).update();
        for (String table : new String[]{"access_sessions","access_challenges","notification_outbox",
                "delivery_reports","release_policies","letter_attachments","letter_contents"}) {
            db.sql("DELETE d FROM "+table+" d JOIN letters l ON l.id=d.letter_id WHERE l.owner_id=?")
                .param(owner).update();
        }
        for (String table : new String[]{"letters","recipients","letter_activity"})
            db.sql("DELETE FROM "+table+" WHERE owner_id=?").param(owner).update();
        for (String table : new String[]{"account_credentials","user_profiles","user_settings"})
            db.sql("DELETE FROM "+table+" WHERE user_id=?").param(owner).update();
        if (db.sql("DELETE FROM users WHERE id=?").param(owner).update()!=1) throw ApiProblem.conflict();
    }

    record Contact(long id,String alias,String email) {}

    private void write(ZipOutputStream zip,String name,byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    @Transactional(readOnly=true)
    public void export(long owner,String password,HttpServletResponse response) throws IOException {
        verify(owner,password,false);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition","attachment; filename=doungyie.zip");
        response.setHeader("Cache-Control","private, no-store");
        try (var zip=new ZipOutputStream(response.getOutputStream())) {
            write(zip,"profile.json",json.writeValueAsBytes(db.sql("""
                SELECT a.email,p.display_name,p.public_code,s.timezone,s.lookup_opt_in
                FROM account_credentials a JOIN user_settings s USING(user_id) LEFT JOIN user_profiles p USING(user_id)
                WHERE a.user_id=?
                """).param(owner).query().singleRow()));
            write(zip,"contacts.json",json.writeValueAsBytes(db.sql("""
                SELECT id,alias,contact_ref,encrypted_contact FROM recipients WHERE owner_id=?
                """).param(owner).query((r,i)->new Contact(r.getLong(1),r.getString(2),
                    crypto.open(r.getBytes(4),"contact:"+owner+":"+r.getString(3)))).list()));
            write(zip,"activity.json",json.writeValueAsBytes(db.sql("""
                SELECT letter_suffix,event_type,occurred_at FROM letter_activity WHERE owner_id=? ORDER BY id
                """).param(owner).query().listOfRows()));
            record Letter(long id, UUID ref) {}
            for (var item : db.sql("SELECT id,public_id FROM letters WHERE owner_id=?")
                    .param(owner).query((r,i)->new Letter(r.getLong(1),UUID.fromString(r.getString(2)))).list()) {
                var draft=drafts.read(owner,item.ref());
                String prefix="letters/"+item.ref()+"/";
                write(zip,prefix+"letter.json",json.writeValueAsBytes(draft));
                for (var media : draft.attachments()) {
                    String ext=switch(media.mediaType()) {
                        case "image/jpeg" -> ".jpg";
                        case "image/png" -> ".png";
                        case "audio/mpeg" -> ".mp3";
                        case "audio/wav" -> ".wav";
                        default -> throw ApiProblem.invalid();
                    };
                    var file=attachments.download(item.id(),draft.version(),UUID.fromString(media.id()));
                    write(zip,prefix+media.id()+ext,file.getBody());
                }
            }
            write(zip,"complete.json",json.writeValueAsBytes(java.util.Map.of("complete",true)));
        }
    }
}

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/me")
class DataController {
    private final AccountData data;
    DataController(AccountData data) { this.data=data; }
    record Proof(@NotBlank @Size(min=12,max=128) String password,Boolean confirm) {}

    @PostMapping("/export")
    void export(Principal principal,@Valid @RequestBody Proof proof,HttpServletResponse response) throws IOException {
        data.export(Long.parseLong(principal.getName()),proof.password(),response);
    }

    @PostMapping("/delete")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void delete(Principal principal,@Valid @RequestBody Proof proof) {
        if (!Boolean.TRUE.equals(proof.confirm())) throw ApiProblem.invalid();
        data.erase(Long.parseLong(principal.getName()),proof.password());
    }
}
