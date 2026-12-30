CREATE TABLE letter_attachments (
    public_id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    object_key VARCHAR(100) CHARACTER SET ascii NOT NULL UNIQUE,
    media_type VARCHAR(32) CHARACTER SET ascii NOT NULL,
    bytes INT NOT NULL,
    scan_status ENUM('CLEAN') NOT NULL,
    FOREIGN KEY (letter_id, version) REFERENCES letter_contents(letter_id, version)
) ENGINE=InnoDB;

CREATE TABLE media_cleanup (
    object_key VARCHAR(100) CHARACTER SET ascii PRIMARY KEY,
    due_at DATETIME(6) NOT NULL,
    INDEX pending (due_at)
) ENGINE=InnoDB;
