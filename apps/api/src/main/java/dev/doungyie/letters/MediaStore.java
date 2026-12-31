package dev.doungyie.letters;

import com.cloudinary.Cloudinary;
import dev.doungyie.shared.ApiProblem;
import java.net.URI;
import java.net.HttpURLConnection;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

public interface MediaStore {
    default boolean usesR2() { return false; }
    void put(String key, byte[] data);
    byte[] get(String key);
    void delete(String key);
}

@Component
@Profile("mysql & !r2")
class CloudinaryStore implements MediaStore {
    private final Cloudinary client;

    CloudinaryStore(@Value("${CLOUDINARY_URL:}") String url) {
        client = url.isBlank() ? null : new Cloudinary(url);
    }

    private ApiProblem unavailable() { return new ApiProblem(503, "MEDIA_UNAVAILABLE"); }

    public void put(String key, byte[] data) {
        if (client == null || key.startsWith("r2/")) throw unavailable();
        try {
            var result = client.uploader().upload(data, Map.of("public_id", key, "resource_type", "raw",
                "type", "authenticated", "overwrite", false, "timeout", 30000));
            if (!key.equals(result.get("public_id")) || !"authenticated".equals(result.get("type"))
                || !"raw".equals(result.get("resource_type"))) throw unavailable();
        } catch (Exception e) {
            throw unavailable();
        }
    }

    public byte[] get(String key) {
        if (client == null || key.startsWith("r2/")) throw unavailable();
        try {
            String url = client.url().secure(true).resourceType("raw").type("authenticated").signed(true).generate(key);
            var connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(15000);
            try {
                if (connection.getResponseCode() != 200) throw unavailable();
                try (var stream = connection.getInputStream()) {
                    byte[] data = stream.readNBytes(MediaFiles.MAX + 29);
                    if (data.length > MediaFiles.MAX + 28) throw unavailable();
                    return data;
                }
            } finally {
                connection.disconnect();
            }
        } catch (Exception e) {
            throw unavailable();
        }
    }

    public void delete(String key) {
        if (client == null || key.startsWith("r2/")) throw unavailable();
        try {
            var result = client.uploader().destroy(key, Map.of("resource_type", "raw",
                "type", "authenticated", "invalidate", true, "timeout", 15000));
            if (!"ok".equals(result.get("result")) && !"not found".equals(result.get("result"))) throw unavailable();
        } catch (Exception e) {
            throw unavailable();
        }
    }
}
