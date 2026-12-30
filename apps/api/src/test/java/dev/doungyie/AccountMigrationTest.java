package dev.doungyie;

import java.sql.DriverManager;
import java.sql.SQLIntegrityConstraintViolationException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "mysql.it", matches = "true")
class AccountMigrationTest {
    @Test
    void upgradesExistingAccountAndPreservesPrivacyDefaults() throws Exception {
        String url = System.getenv("DY_TEST_URL");
        if (url != null) {
            assertTrue(url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/doungyie_test[0-9]*"));
            verifyUpgrade(url, System.getenv("DY_TEST_USER"), System.getenv("DY_TEST_PASSWORD"));
            return;
        }
        try (var mysql = new MySQLContainer("mysql:8.4")) {
            mysql.start();
            verifyUpgrade(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
        }
    }

    private void verifyUpgrade(String url, String user, String password) throws Exception {
        try (var connection = DriverManager.getConnection(url, user, password);
             var sql = connection.createStatement()) {
            var config = Flyway.configure().dataSource(url, user, password);
            assertEquals(1, config.target("1").load().migrate().migrationsExecuted);
            String fixture = "INSERT INTO users(identity_subject) VALUES ('fixture-a')";
            sql.executeUpdate(fixture);
            var flyway = Flyway.configure().dataSource(url, user, password).load();
            assertEquals(11, flyway.migrate().migrationsExecuted);
            assertEquals(0, flyway.migrate().migrationsExecuted);
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> sql.executeUpdate(fixture));
            sql.executeUpdate("INSERT INTO user_profiles(user_id, public_code, display_name) "
                + "SELECT id, 'demo-A', 'Người gửi A' FROM users");
            try (var rows = sql.executeQuery("""
                SELECT identity_subject, email_verified_at, display_name, lookup_opt_in, default_visibility
                FROM users JOIN user_settings ON users.id = user_settings.user_id
                JOIN user_profiles ON users.id = user_profiles.user_id
                """)) {
                assertTrue(rows.next());
                assertEquals("fixture-a", rows.getString(1));
                assertNull(rows.getTimestamp(2));
                assertEquals("Người gửi A", rows.getString(3));
                assertFalse(rows.getBoolean(4));
                assertEquals("PRIVATE", rows.getString(5));
                assertFalse(rows.next());
            }
        }
    }
}
