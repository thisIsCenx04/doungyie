package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UploadPartsTest {
    @Test
    void isolatesPartialFilesAndDropsExpiredOrOutOfOrderParts() throws Exception {
        var clock=mock(Clock.class);
        var parts=new UploadParts(clock,new PrivateData(Base64.getEncoder().encodeToString(new byte[32])));
        UUID letter=UUID.randomUUID(), upload=UUID.randomUUID();
        int total=UploadParts.PART+1;
        byte[] chunk=new byte[UploadParts.PART];
        chunk[17]=51;
        assertNull(parts.accept(1,letter,3,upload,"audio/wav",0,total,new ByteArrayInputStream(chunk)));
        for(long owner:new long[]{2,3})
            assertThrows(ApiProblem.class,()->parts.accept(owner,letter,3,upload,"audio/wav",1,total,
                new ByteArrayInputStream(new byte[]{42})));
        assertThrows(ApiProblem.class,()->parts.accept(1,letter,4,upload,"audio/wav",1,total,
            new ByteArrayInputStream(new byte[]{42})));
        byte[] full=parts.accept(1,letter,3,upload,"audio/wav",1,total,new ByteArrayInputStream(new byte[]{42})).readAllBytes();
        assertEquals(total,full.length);
        assertEquals(51,full[17]);
        assertEquals(42,full[total-1]);
        assertThrows(ApiProblem.class,()->parts.accept(1,letter,3,upload,"audio/wav",1,total,
            new ByteArrayInputStream(new byte[]{42})));
        assertNull(parts.accept(1,letter,3,upload,"audio/wav",0,total,new ByteArrayInputStream(chunk)));
        when(clock.millis()).thenReturn(180000L);
        assertThrows(ApiProblem.class,()->parts.accept(1,letter,3,upload,"audio/wav",1,total,
            new ByteArrayInputStream(new byte[]{42})));
    }
}
