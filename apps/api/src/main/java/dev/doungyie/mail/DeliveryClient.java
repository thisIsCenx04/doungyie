package dev.doungyie.mail;

public interface DeliveryClient {
    MailClient.Result send(String id, String to, String subject, String body);
}
