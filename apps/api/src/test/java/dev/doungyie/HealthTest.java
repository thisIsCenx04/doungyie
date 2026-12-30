package dev.doungyie;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthTest {
    @Test
    void respondsOverHttp(@LocalServerPort int port) {
        var body = RestClient.create().get().uri("http://localhost:" + port + "/health")
            .retrieve().body(String.class);
        assertEquals("{\"status\":\"ok\"}", body);
    }
}
