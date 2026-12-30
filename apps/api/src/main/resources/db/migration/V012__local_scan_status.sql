ALTER TABLE letter_attachments
    MODIFY scan_status ENUM('CLEAN','SKIPPED_LOCAL') NOT NULL;
