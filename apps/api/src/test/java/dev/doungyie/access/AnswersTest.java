package dev.doungyie.access;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnswersTest {
    @Test
    void nfcWhitespaceAndOptionalVietnameseFolding() {
        assertEquals("Đà Lạt", Answers.normalize("  Đa\u0300\t  Lạt  ", false, false));
        assertEquals("Đà Lạt", Answers.normalize("Đà   Lạt", false, false));
        assertEquals("đà lạt", Answers.normalize("Đà Lạt", true, false));
        assertEquals("Da Lat", Answers.normalize("Đà Lạt", false, true));
        assertEquals("da lat", Answers.normalize("Đà Lạt", true, true));
        assertEquals("da lat", Answers.normalize("DA LAT", true, true));
        assertNotEquals(Answers.normalize("đ", false, false), Answers.normalize("d", false, false));
    }
}
