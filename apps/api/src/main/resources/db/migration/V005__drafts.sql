CREATE TABLE letters (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id CHAR(36) CHARACTER SET ascii NOT NULL UNIQUE,
    owner_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    request_id CHAR(36) CHARACTER SET ascii NOT NULL,
    label VARCHAR(120) NOT NULL,
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    state VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    version BIGINT NOT NULL DEFAULT 1,
    first_opened_at DATETIME(6),
    updated_at DATETIME(6) NOT NULL DEFAULT (UTC_TIMESTAMP(6)),
    UNIQUE (owner_id, request_id),
    INDEX owner_list (owner_id, public_id),
    INDEX owner_state (owner_id, state, updated_at),
    FOREIGN KEY (owner_id, recipient_id) REFERENCES recipients(owner_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE letter_contents (
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    ciphertext MEDIUMBLOB NOT NULL,
    key_ref VARCHAR(32) NOT NULL,
    PRIMARY KEY (letter_id, version),
    FOREIGN KEY (letter_id) REFERENCES letters(id)
) ENGINE=InnoDB;
