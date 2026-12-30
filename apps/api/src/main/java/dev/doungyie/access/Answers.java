package dev.doungyie.access;

import java.text.Normalizer;
import java.util.Locale;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

public final class Answers {
    private static final Argon2PasswordEncoder ENCODER =
        Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    private Answers() {}

    public static String normalize(String raw, boolean ignoreCase, boolean ignoreAccents) {
        String input = Normalizer.normalize(raw, Normalizer.Form.NFC).replaceAll("(?U)\\s+", " ").strip();
        if (ignoreCase) input = input.toLowerCase(Locale.ROOT);
        if (ignoreAccents) {
            input = Normalizer.normalize(input, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        }
        return Normalizer.normalize(input, Normalizer.Form.NFC);
    }

    public static String hash(String value) { return ENCODER.encode(value); }
    static boolean matches(String value, String hash) { return hash != null && ENCODER.matches(value, hash); }
}
