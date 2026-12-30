CREATE TABLE release_policies (
    letter_id BIGINT PRIMARY KEY,
    version BIGINT NOT NULL,
    publish_key CHAR(36) CHARACTER SET ascii NOT NULL,
    revoke_key CHAR(36) CHARACTER SET ascii,
    release_at DATETIME(6),
    timezone VARCHAR(64),
    INDEX due (release_at,letter_id),
    FOREIGN KEY (letter_id,version) REFERENCES letter_access(letter_id,version)
) ENGINE=InnoDB;

CREATE TABLE notification_outbox (
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    channel VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY(letter_id,version,event_type,channel),
    FOREIGN KEY (letter_id,version) REFERENCES letter_access(letter_id,version)
) ENGINE=InnoDB;
