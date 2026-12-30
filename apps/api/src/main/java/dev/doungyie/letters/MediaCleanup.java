package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@Profile("mysql & release-worker")
@EnableScheduling
class MediaCleanup {
    private final JdbcClient db;
    private final MediaStore store;

    MediaCleanup(JdbcClient db, MediaStore store) {
        this.db = db;
        this.store = store;
    }

    @Scheduled(fixedDelay = 60000)
    void sweep() {
        for (String key : db.sql("""
            SELECT object_key FROM media_cleanup WHERE due_at<=UTC_TIMESTAMP(6) ORDER BY due_at LIMIT 20
            """).query(String.class).list()) {
            try {
                store.delete(key);
                db.sql("DELETE FROM media_cleanup WHERE object_key=?").param(key).update();
            } catch (ApiProblem error) {
                db.sql("UPDATE media_cleanup SET due_at=UTC_TIMESTAMP(6)+INTERVAL 15 MINUTE WHERE object_key=?")
                    .param(key).update();
            }
        }
    }
}
