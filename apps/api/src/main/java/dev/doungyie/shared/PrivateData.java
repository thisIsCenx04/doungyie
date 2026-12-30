package dev.doungyie.shared;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PrivateData {
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public PrivateData(@Value("${DY_DATA_KEY:}") String encoded) {
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length != 0 && bytes.length != 32) throw new IllegalArgumentException("Invalid data key");
        key = bytes.length == 0 ? null : new SecretKeySpec(bytes, "AES");
    }

    private Cipher cipher(int mode, byte[] nonce, String context) throws GeneralSecurityException {
        if (key == null) throw new ApiProblem(503, "PRIVATE_DATA_UNAVAILABLE");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    public byte[] seal(String value, String context) {
        return sealBytes(value.getBytes(StandardCharsets.UTF_8), context);
    }

    public byte[] sealBytes(byte[] value, String context) {
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        try {
            byte[] data = cipher(Cipher.ENCRYPT_MODE, nonce, context).doFinal(value);
            return ByteBuffer.allocate(nonce.length + data.length).put(nonce).put(data).array();
        } catch (GeneralSecurityException e) {
            throw new ApiProblem(503, "PRIVATE_DATA_UNAVAILABLE");
        }
    }

    public String open(byte[] data, String context) {
        return new String(openBytes(data, context), StandardCharsets.UTF_8);
    }

    public byte[] openBytes(byte[] data, String context) {
        if (data.length < 28) throw new ApiProblem(503, "PRIVATE_DATA_UNAVAILABLE");
        byte[] nonce = new byte[12];
        ByteBuffer.wrap(data).get(nonce);
        try {
            return cipher(Cipher.DECRYPT_MODE, nonce, context).doFinal(data, nonce.length, data.length - nonce.length);
        } catch (GeneralSecurityException e) {
            throw new ApiProblem(503, "PRIVATE_DATA_UNAVAILABLE");
        }
    }
}
