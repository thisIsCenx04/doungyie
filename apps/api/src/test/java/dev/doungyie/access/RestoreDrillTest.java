package dev.doungyie.access;

import dev.doungyie.audit.LetterActivity;
import dev.doungyie.letters.MediaStore;
import dev.doungyie.letters.RestoredAttachments;
import dev.doungyie.shared.ApiProblem;
import static org.mockito.Mockito.*;
import dev.doungyie.shared.PrivateData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="restore.it", matches="true")
class RestoreDrillTest {
    private final int port = Integer.parseInt(System.getenv("DY_RESTORE_PORT"));
    private final String user = System.getenv("DY_TEST_USER");
    private final String password = System.getenv("DY_TEST_PASSWORD");
    private final Clock clock = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"),ZoneOffset.UTC);

    private DriverManagerDataSource source(String schema) {
        return new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port + "/" + schema,user,password);
    }

    private void transfer(String schema, Path file, boolean dump) throws Exception {
        var builder = new ProcessBuilder(dump ? "mysqldump" : "mysql","--no-defaults","--protocol=TCP",
            "--host=127.0.0.1","--port=" + port,"--user=" + user,"--default-character-set=utf8mb4");
        builder.environment().put("MYSQL_PWD",password);
        if (dump) {
            builder.command().addAll(java.util.List.of("--single-transaction","--hex-blob","--skip-add-drop-table",
                "--no-tablespaces","--set-gtid-purged=OFF"));
            builder.redirectOutput(file.toFile());
        } else builder.redirectInput(file.toFile());
        builder.command().add(schema);
        var process = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        if (!process.waitFor(60,TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("MySQL transfer timed out");
        }
        assertEquals(0,process.exitValue());
    }

    private void seed(JdbcClient db, PrivateData key, int id, String state, String token) {
        String ref = UUID.randomUUID().toString();
        db.sql("""
            INSERT INTO letters(id,public_id,owner_id,recipient_id,request_id,label,state)
            VALUES(?,?,1,1,UUID(),'Fixture',?)
            """).params(id,ref,state).update();
        db.sql("INSERT INTO letter_contents VALUES(?,1,?,'v1')")
            .params(id,key.seal("Thư thử nghiệm " + id,"letter:1:" + ref + ":1")).update();
        db.sql("""
            INSERT INTO letter_access(letter_id,version,method,encrypted_prompt,ignore_case,ignore_accents)
            VALUES(?,1,'CODE',X'01',FALSE,FALSE)
            """).param(id).update();
        // Keep even the stale token unexpired to check the independent letter-state gate.
        db.sql("""
            INSERT INTO access_sessions(token_hash,letter_id,version,last_used_at,expires_at)
            VALUES(UNHEX(SHA2(?,256)),?,1,'2030-01-01 00:00:00','2030-01-01 01:00:00')
            """).params(token,id).update();
    }

    @Test
    void restoreEncryptedLettersWithoutDelivery(@TempDir Path temp) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-","");
        String original = "dy_fixture_" + suffix, restored = "dy_restore_" + suffix;
        var admin = JdbcClient.create(source(""));
        admin.sql("CREATE DATABASE " + original).update();
        try {
            admin.sql("CREATE DATABASE " + restored).update();
            try {
                var from = source(original);
                var to = source(restored);
                Flyway.configure().dataSource(from).load().migrate();
                var db = JdbcClient.create(from);
                db.sql("INSERT INTO users(id,identity_subject,status) VALUES(1,'fixture','ACTIVE')").update();
                db.sql("""
                    INSERT INTO recipients(id,owner_id,alias,contact_ref,encrypted_contact)
                    VALUES(1,1,'fixture',UUID(),X'01')
                    """).update();
                byte[] secret = new byte[32];
                new SecureRandom().nextBytes(secret);
                String savedKey = Base64.getEncoder().encodeToString(secret);
                var key = new PrivateData(savedKey);
                seed(db,key,1,"RELEASED","a".repeat(43));
                seed(db,key,2,"REVOKED","b".repeat(43));
                seed(db,key,3,"PAUSED","c".repeat(43));
                UUID attachment = UUID.randomUUID();
                String object = "doungyie/" + UUID.randomUUID() + ".enc";
                var image = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4,4,1),"png",image);
                Path backup = temp.resolve("media.enc");
                Files.write(backup,key.sealBytes(image.toByteArray(),"file:1:" + attachment));
                db.sql("""
                    INSERT INTO letter_attachments(public_id,letter_id,version,object_key,media_type,bytes,scan_status)
                    VALUES(?,1,1,?,'image/png',?,'CLEAN')
                    """).params(attachment.toString(),object,image.size()).update();
                Path file = temp.resolve("fixture.sql");
                transfer(original,file,true);
                assertFalse(Files.readString(file).contains("Thư thử nghiệm"));
                transfer(restored,file,false);
                Flyway.configure().dataSource(to).load().validate();
                var copy = JdbcClient.create(to);
                var restoredKey = new PrivateData(savedKey);
                var checks = new AccessChecks(copy,clock,restoredKey,(email,otp,id)->fail("Unexpected email"));
                var service = new GuestService(copy,checks,clock,restoredKey,new LetterActivity(copy,clock));
                var tx = new TransactionTemplate(new DataSourceTransactionManager(to));
                assertEquals("Thư thử nghiệm 1",tx.execute(s -> service.read("a".repeat(43)).content()));
                var store = mock(MediaStore.class);
                byte[] encrypted = Files.readAllBytes(backup);
                when(store.get(object)).thenReturn(encrypted);
                var reader = new GuestController(service,checks,RestoredAttachments.reader(copy,restoredKey,store,tx));
                assertArrayEquals(image.toByteArray(),reader.file(attachment,"a".repeat(43)).getBody());
                var wrongKey = new PrivateData(Base64.getEncoder().encodeToString(new byte[32]));
                var wrong = RestoredAttachments.reader(copy,wrongKey,store,tx);
                assertThrows(ApiProblem.class,()->wrong.download(1,1,attachment));
                encrypted[encrypted.length-1] ^= 1;
                assertThrows(ApiProblem.class,()->reader.file(attachment,"a".repeat(43)));
                clearInvocations(store);
                for (String value : new String[]{"b","c"}) {
                    assertThrows(ApiProblem.class,()->reader.file(attachment,value.repeat(43)));
                    var error = assertThrows(ApiProblem.class,()->tx.execute(s -> service.read(value.repeat(43))));
                    assertEquals("UNAUTHORIZED",error.getMessage());
                }
                verifyNoInteractions(store);
                assertEquals(0,copy.sql("SELECT COUNT(*) FROM notification_outbox").query(Integer.class).single());
                assertEquals(1,copy.sql("SELECT COUNT(*) FROM letter_activity").query(Integer.class).single());
                assertEquals(0,db.sql("SELECT COUNT(*) FROM letter_activity").query(Integer.class).single());
            } finally {
                admin.sql("DROP DATABASE " + restored).update();
            }
        } finally {
            admin.sql("DROP DATABASE " + original).update();
        }
    }
}
