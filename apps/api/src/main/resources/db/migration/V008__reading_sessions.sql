CREATE TABLE access_sessions (
    token_hash BINARY(32) NOT NULL PRIMARY KEY,
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    last_used_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6),
    INDEX by_expiry (expires_at),
    FOREIGN KEY (letter_id,version) REFERENCES letter_access(letter_id,version)
) ENGINE=InnoDB;
