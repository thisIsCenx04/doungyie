package dev.doungyie.identity;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("mysql")
@EnabledIfSystemProperty(named = "mysql.it", matches = "true")
@Import(IdentityTest.PublishProbe.class)
class IdentityTest {
    @RestController
    static class PublishProbe {
        @PostMapping("/api/v1/letters/sample/publish")
        void publish() {}
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        String url = System.getenv("DY_AUTH_TEST_URL");
        if (url == null) {
            var mysql = new MySQLContainer("mysql:8.4");
            mysql.start();
            properties.add("spring.datasource.url", mysql::getJdbcUrl);
            properties.add("spring.datasource.username", mysql::getUsername);
            properties.add("spring.datasource.password", mysql::getPassword);
        } else {
            assertTrue(url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/doungyie_auth_test[0-9]*"));
            properties.add("spring.datasource.url", () -> url);
            properties.add("spring.datasource.username", () -> System.getenv("DY_TEST_USER"));
            properties.add("spring.datasource.password", () -> System.getenv("DY_TEST_PASSWORD"));
        }
    }

    @MockitoBean IdentityMail mail;
    @MockitoBean Clock clock;
    @Autowired JdbcClient db;
    @LocalServerPort int port;

    private String post(String path, Map<String, String> data, String bearer, int expected) {
        var request = RestClient.create().post().uri("http://localhost:" + port + "/api/v1/" + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (bearer != null) request.headers(headers -> headers.setBearerAuth(bearer));
        return request.body(data).exchange((req, res) -> {
            assertEquals(expected, res.getStatusCode().value(), path);
            if (expected == 429) assertEquals("60", res.getHeaders().getFirst("Retry-After"));
            if (expected == 200 && path.equals("auth/login")) {
                return (String) res.bodyTo(Map.class).get("accessToken");
            }
            return res.bodyTo(String.class);
        });
    }

    @Test
    void verificationRecoveryAndRevocation() {
        Instant start = Instant.parse("2026-12-30T00:00:00Z");
        when(clock.instant()).thenReturn(start);
        var inbox = new AtomicReference<String>();
        doAnswer(call -> {
            inbox.set(call.getArgument(2));
            return null;
        }).when(mail).send(eq("a@example.test"), anyString(), anyString());
        var email = Map.of("email", "A@example.test");
        String password = "example password";
        var credentials = Map.of("email", "a@example.test", "password", password);
        String publish = "letters/sample/publish";
        post("auth/register", Map.of("email", "invalid"), null, 400);
        post("auth/register", email, null, 202);
        var proof = Map.of("token", inbox.get(), "password", password);
        post("auth/register", email, null, 202);
        verify(mail, times(1)).send(eq("a@example.test"), eq("VERIFY"), anyString());
        post("auth/login", credentials, null, 401);
        post(publish, Map.of(), null, 401);
        post("auth/reset-password", proof, null, 400);
        post("auth/verify", proof, null, 204);
        post("auth/verify", proof, null, 400);
        post("auth/register", email, null, 202);
        assertEquals(1, db.sql("SELECT COUNT(*) FROM user_settings WHERE lookup_opt_in=0")
            .query(Integer.class).single());
        String session = post("auth/login", credentials, null, 200);
        post(publish, Map.of(), session, 200);
        String fixture = " WHERE id=(SELECT user_id FROM account_credentials WHERE email=?)";
        db.sql("UPDATE users SET email_verified_at=NULL" + fixture).param("a@example.test").update();
        post(publish, Map.of(), session, 401);
        db.sql("UPDATE users SET email_verified_at=UTC_TIMESTAMP()" + fixture).param("a@example.test").update();
        post("auth/forgot-password", Map.of("email", "other@example.test"), null, 202);
        post("auth/forgot-password", email, null, 202);
        assertNotEquals(proof.get("token"), inbox.get());
        String replacement = "replacement password";
        var reset = Map.of("token", inbox.get(), "password", replacement);
        post("auth/reset-password", reset, null, 204);
        post("auth/reset-password", reset, null, 400);
        post(publish, Map.of(), session, 401);
        post("auth/login", credentials, null, 401);
        var updated = Map.of("email", "a@example.test", "password", replacement);
        String active = post("auth/login", updated, null, 200);
        post("auth/logout", Map.of(), active, 204);
        post(publish, Map.of(), active, 401);
        active = post("auth/login", updated, null, 200);
        post("auth/forgot-password", email, null, 202);
        when(clock.instant()).thenReturn(start.plusSeconds(3600));
        post("auth/reset-password", Map.of("token", inbox.get(), "password", password), null, 400);
        post(publish, Map.of(), active, 401);
    }

    @Test
    void throttlesAnonymousRequestsAndAllowsRetry() {
        Instant start = Instant.parse("2026-12-31T00:00:00Z");
        when(clock.instant()).thenReturn(start);
        var data = Map.of("email", "unknown@example.test");
        for (int i = 0; i < 30; i++) post("auth/forgot-password", data, null, 202);
        assertTrue(post("auth/forgot-password", data, null, 429).contains("RATE_LIMITED"));
        verifyNoInteractions(mail);
        when(clock.instant()).thenReturn(start.plusSeconds(60));
        post("auth/forgot-password", data, null, 202);
    }
}
