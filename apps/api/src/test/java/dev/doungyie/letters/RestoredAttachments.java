package dev.doungyie.letters;

import dev.doungyie.shared.PrivateData;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import static org.mockito.Mockito.mock;

public final class RestoredAttachments {
    private RestoredAttachments() {}

    public static Attachments reader(JdbcClient db, PrivateData key, MediaStore store, TransactionTemplate tx) {
        return new Attachments(db, mock(DraftService.class), mock(MediaFiles.class), key, store, tx);
    }
}
