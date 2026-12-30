package dev.doungyie.shared;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PrivateDataTest {
    @Test
    void requiresKeyAndRejectsSwappedOrDamagedData() {
        assertThrows(ApiProblem.class, () -> new PrivateData("").seal("sample", "contact:A"));
        var data = new PrivateData(Base64.getEncoder().encodeToString(new byte[32]));
        var encrypted = data.seal("sample", "contact:A");
        assertEquals("sample", data.open(encrypted, "contact:A"));
        assertThrows(ApiProblem.class, () -> data.open(encrypted, "contact:B"));
        encrypted[encrypted.length - 1] ^= 1;
        assertThrows(ApiProblem.class, () -> data.open(encrypted, "contact:A"));
    }
}
