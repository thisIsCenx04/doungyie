package dev.doungyie;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfSystemProperty(named = "mysql.it", matches = "true")
@ActiveProfiles("mysql")
class OwnerApiTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String encoded = Base64.getEncoder().encodeToString(key);
        properties.add("DY_DATA_KEY", () -> encoded);
        String url = System.getenv("DY_OWNER_TEST_URL");
        if (url == null) {
            var mysql = new MySQLContainer("mysql:8.4");
            mysql.start();
            properties.add("spring.datasource.url", mysql::getJdbcUrl);
            properties.add("spring.datasource.username", mysql::getUsername);
            properties.add("spring.datasource.password", mysql::getPassword);
        } else {
            assertTrue(url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/doungyie_owner_test[0-9]*"));
            properties.add("spring.datasource.url", () -> url);
            properties.add("spring.datasource.username", () -> System.getenv("DY_TEST_USER"));
            properties.add("spring.datasource.password", () -> System.getenv("DY_TEST_PASSWORD"));
        }
    }

    @LocalServerPort int port;
    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;

    private String owner() {
        String session = UUID.randomUUID().toString();
        String subject = UUID.randomUUID().toString();
        db.sql("INSERT INTO users(identity_subject,email_verified_at,status) VALUES (?,UTC_TIMESTAMP(),'ACTIVE')")
            .param(subject).update();
        long id = db.sql("SELECT id FROM users WHERE identity_subject=?").param(subject).query(Long.class).single();
        db.sql("INSERT INTO user_settings(user_id) VALUES (?)").param(id).update();
        db.sql("INSERT INTO account_tokens VALUES (UNHEX(SHA2(?,256)),?,'SESSION',UTC_TIMESTAMP()+INTERVAL 1 HOUR)")
            .params(session, id).update();
        return session;
    }

    private JsonNode call(String token, String method, String path, Object data, int status) {
        var req = RestClient.create().method(HttpMethod.valueOf(method))
            .uri("http://localhost:" + port + "/api/v1/" + path);
        if (token != null) req.headers(h -> h.setBearerAuth(token));
        if (data != null) req.contentType(MediaType.APPLICATION_JSON).body(data);
        return req.exchange((request, response) -> {
            assertEquals(status, response.getStatusCode().value(), method + " " + path);
            assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
            return status == 204 ? null : json.readTree(response.getBody());
        });
    }

    private long recipient(String session) {
        return call(session, "POST", "recipients",
            Map.of("alias", "B", "email", "b@example.test", "ownerId", 9999), 201).get("id").asLong();
    }

    @Test
    void profileAndContactsAreScopedToTheSession() {
        String a = owner(), other = owner();
        call(null, "GET", "recipients", null, 401);
        assertFalse(call(a, "GET", "me/profile", null, 200).get("lookupOptIn").asBoolean());
        var profile = call(a, "PATCH", "me/profile", Map.of("displayName", "Hà", "lookupOptIn", true), 200);
        assertEquals("Hà", profile.get("displayName").asString());
        assertTrue(profile.get("lookupOptIn").asBoolean());
        assertEquals(profile.get("publicCode"), call(a, "PATCH", "me/profile",
            Map.of("lookupOptIn", false), 200).get("publicCode"));
        assertTrue(call(other, "GET", "me/profile", null, 200).get("publicCode").isNull());
        long before = db.sql("SELECT COUNT(*) FROM users").query(Long.class).single();
        long id = recipient(a);
        assertEquals(before, db.sql("SELECT COUNT(*) FROM users").query(Long.class).single());
        String path = "recipients/" + id;
        assertEquals(0, call(other, "GET", "recipients", null, 200).size());
        call(other, "PATCH", path, Map.of("alias", "X"), 404);
        call(other, "DELETE", path, null, 404);
        call(a, "PATCH", path, Map.of("email", "bad"), 400);
        call(a, "GET", "recipients?limit=101", null, 400);
        assertEquals("b@example.test", call(a, "PATCH", path, Map.of("alias", "Bạn B"), 200).get("email").asString());
        assertEquals(0, call(a, "GET", "recipients?after=" + id, null, 200).size());
        assertEquals("Bạn B", call(a, "GET", "recipients?limit=1", null, 200).get(0).get("alias").asString());
        assertEquals(0, db.sql("SELECT LOCATE('b@example.test',encrypted_contact) FROM recipients WHERE id=?")
            .param(id).query(Integer.class).single());
        call(a, "DELETE", path, null, 204);
        call(a, "DELETE", path, null, 404);
    }
}
