package dev.doungyie;

import dev.doungyie.letters.MediaStore;
import dev.doungyie.mail.DeliveryClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
    "DY_DATA_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "DY_WEB_ORIGIN=https://web.example.test","DY_MAIL_FROM=fixture@example.test",
    "GMAIL_CLIENT_ID=fixture","GMAIL_CLIENT_SECRET=fixture","GMAIL_REFRESH_TOKEN=fixture",
    "R2_ACCOUNT_ID=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","R2_BUCKET=fixture",
    "R2_ACCESS_KEY_ID=fixture","R2_SECRET_ACCESS_KEY=fixture",
    "DY_CRON_SECRET=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
})
@EnabledIfSystemProperty(named="mysql.it", matches="true")
@ActiveProfiles({"railway","gmail","r2","cron","release-worker"})
class RenderProfileTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        String name=System.getenv("DY_RENDER_TEST_DB");
        properties.add("MYSQLHOST",()->"127.0.0.1");
        if (name==null) {
            var mysql=new MySQLContainer("mysql:8.4");
            mysql.start();
            properties.add("MYSQLPORT",mysql::getFirstMappedPort);
            properties.add("MYSQLDATABASE",mysql::getDatabaseName);
            properties.add("MYSQLUSER",mysql::getUsername);
            properties.add("MYSQLPASSWORD",mysql::getPassword);
        } else {
            assertTrue(name.matches("doungyie_render_test[0-9]+"));
            properties.add("MYSQLPORT",()->35397);
            properties.add("MYSQLDATABASE",()->name);
            properties.add("MYSQLUSER",()->System.getenv("DY_TEST_USER"));
            properties.add("MYSQLPASSWORD",()->System.getenv("DY_TEST_PASSWORD"));
        }
    }

    @Test void bootsWithProductionAdapters(@LocalServerPort int port, @Autowired MediaStore store,
                                           @Autowired DeliveryClient mail) {
        assertTrue(store.usesR2());
        assertEquals("GmailClient",mail.getClass().getSimpleName());
        var res=RestClient.create().post().uri("http://127.0.0.1:"+port+"/internal/release-due")
            .header("X-DY-Cron","a".repeat(64)).retrieve().toBodilessEntity();
        assertEquals(204,res.getStatusCode().value());
    }
}
