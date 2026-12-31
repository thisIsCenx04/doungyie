ALTER TABLE notification_outbox
    ADD attempts INT NOT NULL DEFAULT 0,
    ADD next_attempt DATETIME(6),
    ADD INDEX pending_delivery(status,next_attempt);

CREATE TABLE proof_delivery (
    id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
    token_hash BINARY(32),
    challenge_id CHAR(36) CHARACTER SET ascii,
    payload VARBINARY(2048) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    FOREIGN KEY (token_hash) REFERENCES account_tokens(token_hash) ON DELETE CASCADE,
    FOREIGN KEY (challenge_id) REFERENCES access_challenges(id) ON DELETE CASCADE,
    INDEX ready(next_attempt),
    CHECK ((token_hash IS NULL) <> (challenge_id IS NULL))
) ENGINE=InnoDB;
