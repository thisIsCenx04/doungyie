package dev.doungyie.mail;

import dev.doungyie.mail.MailClient.Result;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import static java.nio.charset.StandardCharsets.UTF_8;

@Component
@Profile("mysql & gmail")
final class GmailClient implements DeliveryClient {
    private final HttpClient http;
    private final ObjectMapper json;
    private final InternetAddress from;
    private final String form;

    GmailClient(HttpClient http, ObjectMapper json, String from, String id, String secret, String refresh)
            throws AddressException {
        this.http=http;
        this.json=json;
        this.from=new InternetAddress(from,true);
        this.from.validate();
        if (id.isBlank() || secret.isBlank() || refresh.isBlank())
            throw new IllegalArgumentException("Missing Gmail OAuth credentials");
        form="grant_type=refresh_token&client_id="+URLEncoder.encode(id,UTF_8)
            +"&client_secret="+URLEncoder.encode(secret,UTF_8)+"&refresh_token="+URLEncoder.encode(refresh,UTF_8);
    }

    @org.springframework.beans.factory.annotation.Autowired
    GmailClient(ObjectMapper json, @Value("${DY_MAIL_FROM}") String from,
                @Value("${GMAIL_CLIENT_ID}") String id, @Value("${GMAIL_CLIENT_SECRET}") String secret,
                @Value("${GMAIL_REFRESH_TOKEN}") String refresh) throws AddressException {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),json,from,id,secret,refresh);
    }

    public Result send(String id, String to, String subject, String body) {
        boolean sending=false;
        try {
            var message=new MimeMessage(Session.getInstance(new Properties()));
            var recipient=new InternetAddress(to,true);
            recipient.validate();
            message.setFrom(from);
            message.setRecipient(Message.RecipientType.TO,recipient);
            message.setSubject(subject,"UTF-8");
            message.setText(body,"UTF-8");
            message.saveChanges();
            String address=from.getAddress();
            message.setHeader("Message-ID","<"+id+address.substring(address.lastIndexOf('@'))+">");
            var bytes=new ByteArrayOutputStream();
            message.writeTo(bytes);
            var token=http.send(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
                .timeout(Duration.ofSeconds(8)).header("Content-Type","application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(),HttpResponse.BodyHandlers.ofString());
            if (token.statusCode()!=200)
                return token.statusCode()==429 || token.statusCode()>=500 ? Result.RETRY : Result.FAILED;
            String access=json.readTree(token.body()).path("access_token").asString("");
            if (access.isBlank()) return Result.FAILED;
            String raw=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
            var request=HttpRequest.newBuilder(URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send"))
                .timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+access)
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("raw",raw)))).build();
            sending=true;
            int status=http.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status==200) return Result.SENT;
            if (status==429) return Result.RETRY;
            return status>=400 && status<500 && status!=408 ? Result.FAILED : Result.UNKNOWN;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return sending ? Result.UNKNOWN : Result.RETRY;
        } catch (IOException failure) {
            return sending ? Result.UNKNOWN : Result.RETRY;
        } catch (MessagingException | RuntimeException invalid) {
            return sending ? Result.UNKNOWN : Result.FAILED;
        }
    }
}
