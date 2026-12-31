package dev.doungyie.identity;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

public interface IdentityMail {
    void send(String email, String purpose, String token);
}

// Local development only. No outbound transport or HTTP access to the inbox.
@Component
@Profile("mysql & !smtp & !gmail")
class LocalInbox implements IdentityMail {
    private final java.util.Map<String, String> messages = new java.util.LinkedHashMap<>();

    @Override
    public synchronized void send(String email, String purpose, String token) {
        messages.put(purpose + ":" + email, token);
        if (messages.size() > 100) messages.remove(messages.keySet().iterator().next());
    }
}
