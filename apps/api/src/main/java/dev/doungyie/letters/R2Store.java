package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

@Configuration
@Profile("mysql & r2")
class R2Configuration {
    @Bean S3Client r2Client(@Value("${R2_ACCOUNT_ID}") String account,
                            @Value("${R2_ACCESS_KEY_ID}") String access,
                            @Value("${R2_SECRET_ACCESS_KEY}") String secret) {
        if (!account.matches("[a-fA-F0-9]{32}")) throw new IllegalArgumentException("Invalid R2 account");
        return S3Client.builder().region(Region.of("auto")).forcePathStyle(true)
            .endpointOverride(URI.create("https://"+account+".r2.cloudflarestorage.com"))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(access,secret)))
            .serviceConfiguration(c -> c.chunkedEncodingEnabled(false))
            .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))).build();
    }

    @Bean MediaStore mediaStore(S3Client client, @Value("${R2_BUCKET}") String bucket,
                                 @Value("${CLOUDINARY_URL:}") String legacy) {
        if (!bucket.matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]")) throw new IllegalArgumentException("Invalid R2 bucket");
        return new R2Store(client,bucket,new CloudinaryStore(legacy));
    }
}

record R2Store(S3Client client, String bucket, MediaStore legacy) implements MediaStore {
    public boolean usesR2() { return true; }

    public void put(String key, byte[] data) {
        if (!key.startsWith("r2/")) throw unavailable();
        try {
            client.putObject(PutObjectRequest.builder().bucket(bucket).key(key)
                .contentType("application/octet-stream").ifNoneMatch("*").build(),RequestBody.fromBytes(data));
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    public byte[] get(String key) {
        if (!key.startsWith("r2/")) return legacy.get(key);
        try (var stream = client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())) {
            byte[] data = stream.readNBytes(MediaFiles.MAX + 29);
            if (data.length > MediaFiles.MAX + 28) {
                stream.abort();
                throw unavailable();
            }
            return data;
        } catch (Exception failure) { throw unavailable(); }
    }

    public void delete(String key) {
        if (!key.startsWith("r2/")) {
            legacy.delete(key);
            return;
        }
        try {
            client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    private ApiProblem unavailable() { return new ApiProblem(503,"MEDIA_UNAVAILABLE"); }
}
