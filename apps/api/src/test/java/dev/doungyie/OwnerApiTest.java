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
@ActiveProfiles({"mysql","cron"})
class OwnerApiTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("DY_CRON_SECRET", () -> "a".repeat(64));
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

    @Test void cronRequiresDedicatedSecret() {
        for (String key : new String[]{"", "b".repeat(64), "a".repeat(64), "a".repeat(64)}) {
            var request = RestClient.create().post().uri("http://127.0.0.1:"+port+"/internal/release-due");
            if (!key.isEmpty()) request.header("X-DY-Cron",key);
            int status = request.exchange((req,res) -> res.getStatusCode().value());
            assertEquals(key.startsWith("a") ? 204 : 403,status);
        }
    }

    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;
    @org.springframework.test.context.bean.override.mockito.MockitoBean dev.doungyie.letters.MediaStore store;
    @org.springframework.test.context.bean.override.mockito.MockitoBean dev.doungyie.letters.MediaScanner scanner;
    private final Map<String, byte[]> cloud = new java.util.concurrent.ConcurrentHashMap<>();

    @org.junit.jupiter.api.BeforeEach
    void fakeCloud() {
        org.mockito.Mockito.doAnswer(call -> {
            cloud.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(store).put(org.mockito.Mockito.anyString(), org.mockito.Mockito.any());
        org.mockito.Mockito.when(store.get(org.mockito.Mockito.anyString()))
            .thenAnswer(call -> cloud.get((String)call.getArgument(0)));
    }

    private JsonNode upload(String session, String ref, int version, byte[] bytes, int expected) {
        // Apache retries 503 responses, which would replay this non-idempotent upload.
        return RestClient.builder().requestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory())
            .build().post().uri("http://localhost:" + port + "/api/v1/letters/" + ref + "/attachments")
            .headers(h -> h.setBearerAuth(session)).header("If-Match", "\"" + version + "\"")
            .contentType(MediaType.IMAGE_PNG).body(bytes).exchange((request, response) -> {
                assertEquals(expected, response.getStatusCode().value());
                return json.readTree(response.getBody());
            });
    }

    private byte[] file(String token, String path, int expected) {
        var req = RestClient.create().get().uri("http://localhost:" + port + "/api/v1/" + path);
        if (path.startsWith("reading")) req.header("X-Reading-Token", token);
        else req.headers(h -> h.setBearerAuth(token));
        return req.exchange((request, response) -> {
            assertEquals(expected, response.getStatusCode().value());
            assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
            return response.getBody().readAllBytes();
        });
    }

    @Test
    void mediaRequiresTheCorrectOwnerOrLiveReadingSession() throws Exception {
        String a = owner(), other = owner();
        var draft = Map.of("recipientId",recipient(a),"label","B","content","Media fixture");
        String ref = call(a,"POST","letters",draft,201,UUID.randomUUID().toString()).get("id").asString();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4,4,1), "png", out);
        byte[] png = out.toByteArray();
        upload(other, ref, 1, png, 404);
        upload(a, ref, 1, new byte[]{1,2,3}, 400);
        upload(a, ref, 1, new byte[5242881], 413);
        org.mockito.Mockito.doThrow(new dev.doungyie.shared.ApiProblem(503,"MEDIA_UNAVAILABLE"))
            .doNothing().when(scanner).scan(org.mockito.Mockito.any());
        upload(a, ref, 1, png, 503);
        assertTrue(cloud.isEmpty());
        org.mockito.Mockito.doThrow(new dev.doungyie.shared.ApiProblem(503,"MEDIA_UNAVAILABLE"))
            .when(store).put(org.mockito.Mockito.anyString(),org.mockito.Mockito.any());
        upload(a, ref, 1, png, 503);
        assertTrue(cloud.isEmpty());
        fakeCloud();
        org.mockito.Mockito.when(scanner.skipped()).thenReturn(true);
        var saved = upload(a, ref, 1, png, 200);
        assertEquals(2, saved.get("version").asInt());
        assertEquals(1,cloud.size());
        assertTrue(cloud.keySet().iterator().next().endsWith(".enc"));
        upload(a, ref, 1, png, 409);
        var attachment = saved.get("attachments").get(0);
        String fileId = attachment.get("id").asString();
        assertEquals("SKIPPED_LOCAL",db.sql("SELECT scan_status FROM letter_attachments WHERE public_id=?")
            .param(fileId).query(String.class).single());
        assertEquals(3, attachment.size());
        String path = "letters/" + ref;
        String ownerFile = path + "/attachments/" + fileId;
        file(other, ownerFile, 404);
        byte[] bytes = file(a, ownerFile, 200);
        assertNotNull(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes)));
        assertFalse(java.util.Arrays.equals(bytes, cloud.values().iterator().next()));
        var settings = Map.of("method","CODE","question","Tên mèo?","answers",java.util.List.of("Bông"),
            "ignoreCase",false,"ignoreAccents",false);
        String code = call(a,"PUT",path+"/access",settings,200,"\"2\"").get("code").asString();
        call(a,"POST",path+"/publish",Map.of("mode","DIRECT","visibility","PRIVATE"),200,UUID.randomUUID().toString(),3);
        String token = readToken(ref, code);
        String guestFile = "reading-session/files/" + fileId;
        file(a, guestFile, 401);
        var another = Map.of("recipientId",recipient(other),"label","C","content","Other fixture");
        String second = call(other,"POST","letters",another,201,UUID.randomUUID().toString()).get("id").asString();
        var different = upload(other,second,1,png,200).get("attachments").get(0).get("id").asString();
        file(token,"reading-session/files/" + different,404);
        String otherFile = "letters/" + second + "/attachments/" + different;
        assertTrue(call(other,"DELETE",otherFile,null,200,"\"2\"").get("attachments").isEmpty());
        file(other,otherFile,404);
        call(token,"POST","reading-session/reports",null,204);
        assertArrayEquals(bytes,file(token,guestFile,200));
        org.mockito.Mockito.when(scanner.skipped()).thenReturn(false);
        org.mockito.Mockito.doThrow(dev.doungyie.shared.ApiProblem.invalid()).when(scanner).scan(org.mockito.Mockito.any());
        file(token,guestFile,400);
        call(a,"POST",path+"/revoke",null,200,UUID.randomUUID().toString(),3);
        file(token,guestFile,401);
    }
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;

    private String readToken(String ref, String code) {
        String id = call(null, "POST", "challenges", Map.of("letterRef", ref), 201).get("id").asString();
        String base = "challenges/" + id;
        call(null, "POST", base + "/answer", Map.of("answer", "Bông"), 400);
        var prompt = call(null, "POST", base + "/verify", Map.of("proof", code), 200);
        assertEquals("Tên mèo?", prompt.get("question").asString());
        var session = call(null, "POST", base + "/answer", Map.of("answer", "Bông"), 200);
        call(null, "POST", base + "/answer", Map.of("answer", "Bông"), 400);
        return session.get("token").asString();
    }

    @Test
    void guestSeesOnlyFiveLabelsAndReadsOneLetterUntilRevokedOrExpired() throws Exception {
        String owner = owner();
        var profile = call(owner, "PATCH", "me/profile", Map.of("displayName", "A", "lookupOptIn", true), 200);
        var codes = new java.util.LinkedHashMap<String, String>();
        for (char name : "BCDEFG".toCharArray()) {
            var draft = Map.of("recipientId", recipient(owner), "label", "Gửi " + name, "content", "<i>" + name + "</i>");
            String ref = call(owner, "POST", "letters", draft, 201, UUID.randomUUID().toString()).get("id").asString();
            var settings = Map.of("method", "CODE", "question", "Tên mèo?", "answers", java.util.List.of("Bông"),
                "ignoreCase", false, "ignoreAccents", false);
            String path = "letters/" + ref;
            String code = call(owner, "PUT", path + "/access", settings, 200, "\"1\"").get("code").asString();
            codes.put(ref, code);
            call(owner, "POST", path + "/publish", Map.of("mode", "DIRECT", "visibility",
                name == 'G' ? "PRIVATE" : "PUBLIC"), 200, UUID.randomUUID().toString());
        }
        var query = Map.of("code", profile.get("publicCode").asString());
        var directory = call(null, "POST", "lookup", query, 200);
        assertEquals(2, directory.size());
        assertEquals(5, directory.get("letters").size());
        if ("true".equals(System.getenv("DY_WEB_E2E"))) {
            var process = new ProcessBuilder("node", "--test", "../../tests/e2e/web.test.mjs")
                .redirectErrorStream(true).redirectOutput(new java.io.File("target/guest-web.log"));
            String ref = directory.get("letters").get(4).get("ref").asString();
            process.environment().put("DY_FIXTURE_API", "http://127.0.0.1:" + port);
            process.environment().put("DY_FIXTURE_CODE", query.get("code"));
            process.environment().put("DY_FIXTURE_PROOF", codes.get(ref));
            String password = UUID.randomUUID().toString();
            db.sql("""
                INSERT INTO account_credentials(user_id,email,password_hash)
                SELECT user_id,?,? FROM account_tokens WHERE token_hash=UNHEX(SHA2(?,256))
                """).params("sender@example.test", passwords.encode(password), owner()).update();
            db.sql("""
                INSERT INTO account_credentials(user_id,email,password_hash)
                SELECT user_id,?,? FROM account_tokens WHERE token_hash=UNHEX(SHA2(?,256))
                """).params("support@example.test",passwords.encode(password),operator()).update();
            process.environment().put("DY_FIXTURE_PASSWORD", password);
            var browser = process.start();
            if (!browser.waitFor(90, java.util.concurrent.TimeUnit.SECONDS)) {
                browser.destroy();
                fail("Browser timed out. See target/guest-web.log");
            }
            assertEquals(0, browser.exitValue(), "See target/guest-web.log");
            assertEquals(java.time.LocalDateTime.of(2040, 5, 1, 3, 30), db.sql("""
                SELECT p.release_at FROM release_policies p JOIN letters l ON l.id=p.letter_id
                JOIN account_credentials a ON a.user_id=l.owner_id
                WHERE a.email=? AND p.timezone=? AND l.state='REVOKED'
                """).params("sender@example.test","Asia/Ho_Chi_Minh")
                .query(java.time.LocalDateTime.class).single());
        }
        for (var item : directory.get("letters")) {
            assertEquals(3, item.size());
            assertEquals("LOCKED", item.get("state").asString());
            assertNotEquals("Gửi G", item.get("label").asString());
        }
        var refs = codes.keySet().iterator();
        String b = refs.next(), c = refs.next(), d = refs.next();
        String token = readToken(b, codes.get(b));
        call(null, "GET", "reading-session", null, 401);
        call(owner, "GET", "reading-session", null, 401);
        var reading = call(token, "GET", "reading-session?letterRef=" + c, null, 200);
        assertEquals("<i>B</i>", reading.get("content").asString());
        call(owner, "POST", "letters/" + b + "/revoke", null, 200, UUID.randomUUID().toString());
        call(token, "GET", "reading-session", null, 401);
        String second = readToken(c, codes.get(c));
        call(second, "DELETE", "reading-session", null, 204);
        call(second, "GET", "reading-session", null, 401);
        String third = readToken(d, codes.get(d));
        var now = clock.instant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(900));
        call(third, "GET", "reading-session", null, 401);
        call(owner, "PATCH", "me/profile", Map.of("lookupOptIn", false), 200);
        call(null, "POST", "lookup", query, 404);
        String e = refs.next();
        String active = readToken(e, codes.get(e));
        for (int minutes : new int[]{10, 20, 30, 40, 50}) {
            org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(900 + minutes * 60));
            call(active, "GET", "reading-session", null, 200);
        }
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(4500));
        call(active, "GET", "reading-session", null, 401);
    }

    @Autowired dev.doungyie.release.ReleaseService releaseService;

    @Test
    void releasesOnceAtUtcBoundaryAndRevocationStopsAccess() throws Exception {
        String session = owner();
        var at = clock.instant().plusSeconds(120).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var draft = Map.of("recipientId", recipient(session), "label", "Gửi B", "content", "scheduled fixture");
        String id = call(session, "POST", "letters", draft, 201, UUID.randomUUID().toString()).get("id").asString();
        String path = "letters/" + id;
        var settings = Map.of("method", "CODE", "question", "Q", "answers", java.util.List.of("A"),
            "ignoreCase", false, "ignoreAccents", false);
        call(session, "PUT", path + "/access", settings, 200, "\"1\"");
        String key = UUID.randomUUID().toString();
        var schedule = Map.of("mode", "SCHEDULED", "visibility", "PUBLIC", "releaseAt", at.toString(),
            "timezone", "Asia/Ho_Chi_Minh");
        call(session, "POST", path + "/publish", Map.of("mode", "SCHEDULED", "visibility", "PUBLIC"), 400, key);
        assertEquals("ARMED", call(session, "POST", path + "/publish", schedule, 200, key).get("state").asString());
        call(session, "PATCH", path, Map.of("label", "X"), 409, "\"2\"");
        org.mockito.Mockito.when(clock.instant()).thenReturn(at.minusNanos(1000));
        assertEquals(0, releaseService.releaseDue());
        assertThrows(dev.doungyie.shared.ApiProblem.class, () -> access.start(id, "test"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(at);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<Integer> task = () -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return releaseService.releaseDue();
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertEquals(1, first.get() + second.get());
        }
        assertEquals(0, releaseService.releaseDue());
        assertEquals(1, db.sql("""
            SELECT COUNT(*) FROM notification_outbox n JOIN letters l ON l.id=n.letter_id WHERE public_id=?
            """).param(id).query(Integer.class).single());
        String challenge = access.start(id, "test");
        String revokeKey = UUID.randomUUID().toString();
        call(owner(), "POST", path + "/revoke", null, 404, revokeKey);
        call(session, "POST", path + "/revoke", null, 200, revokeKey);
        call(session, "POST", path + "/revoke", null, 200, revokeKey);
        assertNull(access.verify(challenge, "anything", "test"));
        assertThrows(dev.doungyie.shared.ApiProblem.class, () -> access.start(id, "test"));
        assertEquals("REVOKED", call(session, "GET", path, null, 200).get("state").asString());
        var events = call(session, "GET", "me/activity", null, 200);
        assertEquals(5, events.size());
        assertEquals("REVOKED", events.get(0).get("event").asString());
        assertEquals("RELEASED", events.get(1).get("event").asString());
        assertEquals("ARMED", events.get(2).get("event").asString());
        assertEquals(id.substring(id.length() - 8), events.get(0).get("reference").asString());
        assertEquals(3, events.get(0).size());
        assertEquals(0, call(owner(), "GET", "me/activity", null, 200).size());
        call(null, "GET", "me/activity", null, 401);
    }

    @Autowired dev.doungyie.access.AccessChecks access;
    @org.springframework.test.context.bean.override.mockito.MockitoBean dev.doungyie.access.OtpMail otpMail;
    @org.springframework.test.context.bean.override.mockito.MockitoBean java.time.Clock clock;

    @org.junit.jupiter.api.BeforeEach
    void setClock() {
        org.mockito.Mockito.when(clock.instant()).thenReturn(java.time.Instant.now());
    }

    private String protectedDraft(String session, String method) {
        return protectedDraft(session,method,"b@example.test");
    }

    private String protectedDraft(String session, String method, String email) {
        long recipientId=call(session,"POST","recipients",Map.of("alias","B","email",email),201).get("id").asLong();
        var draft = Map.of("recipientId", recipientId, "label", "Gửi B", "content", "private fixture");
        String id = call(session, "POST", "letters", draft, 201, UUID.randomUUID().toString()).get("id").asString();
        var settings = Map.of("method", method, "question", "Thành phố nào?", "answers", java.util.List.of("Đà Lạt"),
            "ignoreCase", true, "ignoreAccents", false);
        String path = "letters/" + id + "/access";
        call(owner(), "PUT", path, settings, 404, "\"1\"");
        var result = call(session, "PUT", path, settings, 200, "\"1\"");
        assertEquals(2, result.get("version").asInt());
        call(session, "PUT", path, settings, 409, "\"1\"");
        assertThrows(dev.doungyie.shared.ApiProblem.class, () -> access.start(id, "source"));
        String publish = "letters/" + id + "/publish";
        String key = UUID.randomUUID().toString();
        var release = Map.of("mode", "DIRECT", "visibility", "PRIVATE");
        call(owner(), "POST", publish, release, 404, key);
        assertEquals("RELEASED", call(session, "POST", publish, release, 200, key).get("state").asString());
        call(session, "POST", publish, release, 200, key);
        call(session, "POST", publish, release, 409, UUID.randomUUID().toString());
        if ("CODE".equals(method)) {
            String limited = access.start(id, "another");
            for (int i = 0; i < 5; i++) assertNull(access.verify(limited, "wrong", "another"));
            assertEquals("RATE_LIMITED", assertThrows(dev.doungyie.shared.ApiProblem.class,
                () -> access.verify(limited, "wrong", "another")).getMessage());
            var challenge = access.start(id, "source");
            assertNull(access.answer(challenge, "đà lạt", "source"));
            String code = result.get("code").asString();
            assertEquals("Thành phố nào?", access.verify(challenge, code, "source"));
            assertNull(access.verify(challenge, code, "source"));
            assertNull(access.answer(challenge, "DA LAT", "source"));
            assertNotNull(access.answer(challenge, "đà    lạt", "source"));
            assertNull(access.answer(challenge, "đà lạt", "source"));
        }
        return id;
    }

    @Test
    void privateCodeAndQuestionAreSeparateAndCannotBeReplayed() {
        String id = protectedDraft(owner(), "CODE");
        assertThrows(dev.doungyie.shared.ApiProblem.class, () -> access.start(id, "new"));
    }

    @Test
    void otpExpiresAtFiveMinutesAndResendingReplacesThePreviousChallenge() throws Exception {
        String id = protectedDraft(owner(), "OTP");
        var mail = new java.util.concurrent.atomic.AtomicReference<String>();
        org.mockito.Mockito.doAnswer(invocation -> {
            mail.set(invocation.getArgument(1));
            return null;
        }).when(otpMail).send(org.mockito.Mockito.eq("b@example.test"), org.mockito.Mockito.anyString(),org.mockito.Mockito.any());
        var now = clock.instant();
        String first = access.start(id, "one");
        String old = mail.get();
        assertNotNull(old);
        assertThrows(dev.doungyie.shared.ApiProblem.class, () -> access.start(id, "one"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(60));
        String second = access.start(id, "one");
        assertNull(access.verify(first, old, "one"));
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<String> verify = () -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return access.verify(second, mail.get(), "one");
            };
            var left = pool.submit(verify);
            var right = pool.submit(verify);
            assertEquals(java.util.List.of("Thành phố nào?"), java.util.stream.Stream.of(left.get(), right.get())
                .filter(java.util.Objects::nonNull).toList());
        }
        assertNull(access.verify(second, mail.get(), "one"));
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(120));
        String third = access.start(id, "one");
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(420));
        assertNull(access.verify(third, mail.get(), "one"));
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void draftsArePrivateAndOnlyOneConcurrentSaveWins(org.springframework.boot.test.system.CapturedOutput output)
            throws Exception {
        String a = owner(), b = owner();
        long id = recipient(a), foreign = recipient(b);
        String key = UUID.randomUUID().toString();
        var draft = Map.of("label", "Gửi B", "recipientId", id, "content", "Chào mùa hè");
        call(b, "POST", "letters", draft, 404, key);
        call(a, "POST", "letters", draft, 400);
        var saved = call(a, "POST", "letters", draft, 201, key);
        assertEquals(saved, call(a, "POST", "letters", draft, 201, key));
        assertEquals(1, saved.get("version").asInt());
        String path = "letters/" + saved.get("id").asString();
        call(a, "POST", "letters", Map.of("recipientId", id, "label", "C", "content", "new"), 409, key);
        call(b, "GET", path, null, 404);
        call(b, "PATCH", path, draft, 404, "\"1\"");
        call(b, "DELETE", path, null, 404, "\"1\"");
        call(a, "PATCH", path, Map.of("recipientId", foreign), 404, "\"1\"");
        call(a, "DELETE", "recipients/" + id, null, 409);
        call(a, "PATCH", "recipients/" + id, Map.of("email", "changed@example.test"), 409);
        var list = call(a, "GET", "letters", null, 200);
        assertEquals(1, list.size());
        assertFalse(list.get(0).has("content"));
        assertEquals(0, call(b, "GET", "letters", null, 200).size());
        assertEquals(0, db.sql("""
            SELECT LOCATE(CAST(? AS BINARY),ciphertext) FROM letter_contents c
            JOIN letters l ON l.id=c.letter_id WHERE l.public_id=?
            """).params("Chào mùa hè", saved.get("id").asString()).query(Integer.class).single());
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = java.util.stream.Stream.of("first", "second").map(body -> pool.submit(() -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return call(a, "PATCH", path, Map.of("content", body), 0, "\"1\"");
            })).toList();
            var one = tasks.get(0).get();
            var two = tasks.get(1).get();
            assertNotEquals(one.has("version"), two.has("version"));
            assertEquals("CONFLICT", (one.has("version") ? two : one).get("code").asString());
            var current = call(a, "GET", path, null, 200);
            assertEquals(2, current.get("version").asInt());
            assertEquals(one.has("version") ? "first" : "second", current.get("content").asString());
        }
        call(a, "DELETE", path, null, 409, "\"1\"");
        call(a, "DELETE", path, null, 204, "\"2\"");
        call(a, "GET", path, null, 404);
        call(a, "DELETE", "recipients/" + id, null, 204);
        assertFalse(output.getAll().contains("Chào mùa hè"));
        assertFalse(output.getAll().contains("b@example.test"));
    }

    @Autowired dev.doungyie.shared.PrivateData crypto;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;

    @Test
    void mailRetriesOnlyKnownFailuresAndNeverSendsRevokedNotices() {
        var client=org.mockito.Mockito.mock(dev.doungyie.mail.MailClient.class);
        var delivery=new dev.doungyie.mail.MailDelivery(db,crypto,client,tx,clock,"https://example.test");
        var queue=new dev.doungyie.mail.ProofQueue(db,crypto);
        String sender=owner();
        String address="delivery@example.test";
        String ref=protectedDraft(sender,"OTP",address);
        String challenge=access.start(ref,"proof-source");
        queue.send(address,"123456",UUID.fromString(challenge));
        var now=clock.instant();
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(5));
        org.mockito.Mockito.when(client.send(org.mockito.Mockito.anyString(),org.mockito.Mockito.eq(address),
            org.mockito.Mockito.anyString(),org.mockito.Mockito.anyString())).thenReturn(
            dev.doungyie.mail.MailClient.Result.SENT,dev.doungyie.mail.MailClient.Result.RETRY,
            dev.doungyie.mail.MailClient.Result.SENT);
        delivery.deliverProof();
        org.mockito.Mockito.verify(client).send(org.mockito.Mockito.eq("proof-"+challenge),org.mockito.Mockito.eq(address),
            org.mockito.Mockito.anyString(),org.mockito.Mockito.contains("123456"));
        db.sql("""
            UPDATE notification_outbox n JOIN letters l ON n.letter_id=l.id SET n.next_attempt=UTC_TIMESTAMP(6)
            WHERE l.public_id=?
            """).param(ref).update();
        delivery.deliverNotice();
        delivery.deliverNotice();
        org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(45));
        delivery.deliverNotice();
        delivery.deliverNotice();
        org.mockito.Mockito.verify(client,org.mockito.Mockito.times(2)).send(org.mockito.Mockito.eq("letter-"+ref),
            org.mockito.Mockito.eq(address),org.mockito.Mockito.anyString(),org.mockito.Mockito.contains("/#letter="+ref));
        assertEquals("SENT",db.sql("""
            SELECT n.status FROM notification_outbox n JOIN letters l ON n.letter_id=l.id WHERE l.public_id=?
            """).param(ref).query(String.class).single());
        String other=owner(), cancelled=protectedDraft(other,"OTP");
        db.sql("""
            UPDATE notification_outbox n JOIN letters l ON n.letter_id=l.id SET n.next_attempt=UTC_TIMESTAMP(6)
            WHERE l.public_id=?
            """).param(cancelled).update();
        call(other,"POST","letters/"+cancelled+"/revoke",null,200,UUID.randomUUID().toString());
        delivery.deliverNotice();
        org.mockito.Mockito.verifyNoMoreInteractions(client);
    }

    @Test
    void accountProofsAreEncryptedAndResetInvalidatesOldMessages() {
        var client=org.mockito.Mockito.mock(dev.doungyie.mail.MailClient.class);
        var delivery=new dev.doungyie.mail.MailDelivery(db,crypto,client,tx,clock,"https://example.test");
        var queue=new dev.doungyie.mail.ProofQueue(db,crypto);
        String session=owner();
        String email="auth-delivery@example.test";
        long user=db.sql("SELECT user_id FROM account_tokens WHERE token_hash=UNHEX(SHA2(?,256))")
            .param(session).query(Long.class).single();
        db.sql("INSERT INTO account_credentials(user_id,email) VALUES(?,?)").params(user,email).update();
        var after=clock.instant().plusSeconds(15);
        org.mockito.Mockito.when(clock.instant()).thenReturn(after);
        for (String purpose : java.util.List.of("VERIFY","RESET")) {
            String token=UUID.randomUUID().toString();
            db.sql("INSERT INTO account_tokens VALUES(UNHEX(SHA2(?,256)),?,?,UTC_TIMESTAMP()+INTERVAL 15 MINUTE)")
                .params(token,user,purpose).update();
            queue.send(email,purpose,token);
            assertEquals(0,db.sql("SELECT LOCATE(CAST(? AS BINARY),payload) FROM proof_delivery WHERE token_hash=UNHEX(SHA2(?,256))")
                .params(token,token).query(Integer.class).single());
            if ("RESET".equals(purpose)) db.sql("DELETE FROM account_tokens WHERE user_id=?").param(user).update();
            delivery.deliverProof();
            if ("VERIFY".equals(purpose)) org.mockito.Mockito.verify(client).send(org.mockito.Mockito.anyString(),
                org.mockito.Mockito.eq(email),org.mockito.Mockito.contains("Xác minh"),org.mockito.Mockito.contains(token));
        }
        org.mockito.Mockito.verifyNoMoreInteractions(client);
    }

    @Test
    void dataExportAndErasureRequireCurrentPasswordAndExcludeOtherAccounts() throws Exception {
        String session=owner(), other=owner();
        String secret=UUID.randomUUID().toString();
        db.sql("""
            INSERT INTO account_credentials(user_id,email,password_hash)
            SELECT user_id,?,? FROM account_tokens WHERE token_hash=UNHEX(SHA2(?,256))
            """).params("erase@example.test",passwords.encode(secret),session).update();
        String ref=protectedDraft(session,"OTP","erase-recipient@example.test");
        String foreign=protectedDraft(other,"OTP","foreign@example.test");
        var proof=Map.of("password",secret);
        call(session,"POST","me/export",Map.of("password","invalid-test-password"),403);
        call(session,"POST","me/delete",proof,400);
        call(session,"POST","me/delete",Map.of("password","invalid-test-password","confirm",true),403);
        String challenge=access.start(ref,"account-test");
        call(session,"POST","letters/"+ref+"/reports",null,204);
        var draft=call(session,"POST","letters",Map.of("recipientId",recipient(session),"label","Local","content","Draft"),
            201,UUID.randomUUID().toString());
        var png=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4,4,1),"png",png);
        upload(session,draft.get("id").asString(),1,png.toByteArray(),200);
        var result=RestClient.create().post().uri("http://localhost:"+port+"/api/v1/me/export")
            .headers(h->h.setBearerAuth(session)).contentType(MediaType.APPLICATION_JSON).body(proof)
            .retrieve().toEntity(byte[].class);
        assertTrue(result.getHeaders().getCacheControl().contains("no-store"));
        var entries=new java.util.HashMap<String,String>();
        try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(result.getBody()))) {
            for(var entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry())
                entries.put(entry.getName(),new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue(entries.containsKey("complete.json"));
        assertTrue(entries.keySet().stream().anyMatch(name->name.endsWith(".png")));
        assertTrue(entries.get("letters/"+ref+"/letter.json").contains("private fixture"));
        assertTrue(entries.get("contacts.json").contains("erase-recipient@example.test"));
        assertFalse(entries.toString().contains(foreign));
        assertFalse(entries.toString().contains(secret));
        call(session,"POST","me/delete",Map.of("password",secret,"confirm",true),204);
        call(session,"GET","letters",null,401);
        assertNull(access.verify(challenge,"123456","account-test"));
        assertEquals(0,db.sql("SELECT COUNT(*) FROM account_credentials WHERE email='erase@example.test'").query(Integer.class).single());
        assertEquals(1,db.sql("SELECT COUNT(*) FROM media_cleanup WHERE object_key=?")
            .param(cloud.keySet().iterator().next()).query(Integer.class).single());
        call(other,"GET","letters/"+foreign,null,200);
    }

    private String operator() {
        String staff = owner();
        db.sql("""
            INSERT INTO support_operators(user_id)
            SELECT user_id FROM account_tokens WHERE token_hash=UNHEX(SHA2(?,256))
            """).param(staff).update();
        return staff;
    }

    @Test
    void supportHoldsBlockScheduledReleaseAndLimitBulkChanges() {
        String staff = operator(), sender = owner();
        var at = clock.instant().plusSeconds(120).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var draft = Map.of("recipientId",recipient(sender),"label","B","content","private");
        var policy = Map.of("method","CODE","question","Q","answers",java.util.List.of("A"),
            "ignoreCase",false,"ignoreAccents",false);
        var schedule = Map.of("mode","SCHEDULED","visibility","PRIVATE","releaseAt",at.toString(),
            "timezone","Asia/Ho_Chi_Minh");
        String retry = "";
        for (int i=0;i<11;i++) {
            String ref = call(sender,"POST","letters",draft,201,UUID.randomUUID().toString()).get("id").asString();
            String path = "letters/" + ref;
            call(sender,"PUT",path+"/access",policy,200,"\"1\"");
            call(sender,"POST",path+"/publish",schedule,200,UUID.randomUUID().toString());
            call(sender,"POST",path+"/reports",null,204);
            String report = db.sql("""
                SELECT r.id FROM delivery_reports r JOIN letters l ON r.letter_id=l.id WHERE l.public_id=?
                """).param(ref).query(String.class).single();
            retry = "support/reports/" + report + "/pause";
            call(staff,"POST",retry,null,i==10 ? 429 : 204);
        }
        org.mockito.Mockito.when(clock.instant()).thenReturn(at);
        assertEquals(1,releaseService.releaseDue());
        org.mockito.Mockito.when(clock.instant()).thenReturn(at.plusSeconds(900));
        call(staff,"POST",retry,null,204);
    }

    @Test
    void supportCanOnlyPauseReportedLetters() {
        String staff = operator(), sender = owner();
        String id = protectedDraft(sender,"OTP");
        String path = "letters/" + id;
        String reports = "support/reports";
        call(staff,"GET",path,null,403);
        call(staff,"GET","letters",null,403);
        call(sender,"GET",reports,null,403);
        call(owner(),"POST",path+"/reports",null,404);
        call(sender,"POST",path+"/reports",null,204);
        call(sender,"POST",path+"/reports",null,204);
        var queue = call(staff,"GET",reports,null,200);
        var report = queue.valueStream().filter(r -> "OWNER".equals(r.get("source").asString())).findFirst().orElseThrow();
        assertEquals(3,report.size());
        assertFalse(report.toString().contains(id));
        String pause = reports + "/" + report.get("id").asString() + "/pause";
        call(sender,"POST",pause,null,403);
        call(staff,"POST",pause,null,204);
        call(staff,"POST",pause,null,204);
        assertEquals("PAUSED",call(sender,"GET",path,null,200).get("state").asString());
        assertThrows(dev.doungyie.shared.ApiProblem.class,()->access.start(id,"test"));
        assertEquals("CANCELLED",db.sql("""
            SELECT status FROM notification_outbox n JOIN letters l ON n.letter_id=l.id WHERE l.public_id=?
            """).param(id).query(String.class).single());
        call(sender,"POST",path+"/revoke",null,200,UUID.randomUUID().toString());
    }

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
        return call(token, method, path, data, status, null);
    }

    private JsonNode call(String token, String method, String path, Object data, int status, String condition) {
        return call(token,method,path,data,status,condition,2);
    }

    private JsonNode call(String token, String method, String path, Object data, int status, String condition, int version) {
        var req = RestClient.builder().requestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory())
            .build().method(HttpMethod.valueOf(method))
            .uri("http://localhost:" + port + "/api/v1/" + path);
        if (token != null && path.startsWith("reading-session")) req.header("X-Reading-Token", token);
        else if (token != null) req.headers(h -> h.setBearerAuth(token));
        if (condition != null) req.header(method.equals("POST") ? "Idempotency-Key" : "If-Match", condition);
        if (path.endsWith("/publish") || path.endsWith("/revoke")) req.header("If-Match", "\"" + version + "\"");
        if (data != null) req.contentType(MediaType.APPLICATION_JSON).body(data);
        return req.exchange((request, response) -> {
            if (status != 0) assertEquals(status, response.getStatusCode().value(), method + " " + path);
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
        assertEquals(0, db.sql("SELECT LOCATE(?,encrypted_contact) FROM recipients WHERE id=?")
            .params("b@example.test", id).query(Integer.class).single());
        call(a, "DELETE", path, null, 204);
        call(a, "DELETE", path, null, 404);
    }
}
