package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.core.sync.RequestBody;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class R2StoreTest {
    @Test void routesByPersistedKeyAndNeverFallsBackOnFailure() {
        var old = mock(MediaStore.class);
        var s3 = mock(S3Client.class);
        var store = new R2Store(s3,"private",old);
        String key = "doungyie/file.enc";
        assertTrue(store.usesR2());
        store.get(key);
        store.delete(key);
        verify(old).get(key);
        verify(old).delete(key);
        verifyNoInteractions(s3);
        store.put("r2/"+key,new byte[]{42});
        verify(s3).putObject(eq(PutObjectRequest.builder().bucket("private").key("r2/"+key)
            .contentType("application/octet-stream").ifNoneMatch("*").build()),any(RequestBody.class));
        store.delete("r2/"+key);
        verify(s3).deleteObject(DeleteObjectRequest.builder().bucket("private").key("r2/"+key).build());
        when(s3.getObject(any(GetObjectRequest.class))).thenThrow(new IllegalStateException());
        assertThrows(ApiProblem.class,()->store.get("r2/"+key));
        verifyNoMoreInteractions(old);
    }
}
