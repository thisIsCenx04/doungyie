package dev.doungyie.access;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

public interface OtpMail {
    void send(String email, String otp);
}

@Component
@Profile("mysql")
class LocalOtpInbox implements OtpMail {
    private final java.util.LinkedHashMap<String, String> messages = new java.util.LinkedHashMap<>();

    @Override
    public synchronized void send(String email, String otp) {
        messages.put(email, otp);
        if (messages.size() > 100) messages.pollFirstEntry();
    }
}
