CREATE TABLE letter_access (
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    method ENUM('OTP','CODE') NOT NULL,
    encrypted_prompt VARBINARY(1300) NOT NULL,
    ignore_case BOOLEAN NOT NULL,
    ignore_accents BOOLEAN NOT NULL,
    code_hash VARCHAR(255),
    PRIMARY KEY (letter_id,version),
    FOREIGN KEY (letter_id,version) REFERENCES letter_contents(letter_id,version) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE security_answers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    answer_hash VARCHAR(255) NOT NULL,
    FOREIGN KEY (letter_id,version) REFERENCES letter_access(letter_id,version) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE access_challenges (
    destination BINARY(32),
    source_bucket BINARY(32) NOT NULL,
    INDEX by_target (destination,created_at),
    INDEX by_source (source_bucket,created_at),
    id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
    letter_id BIGINT NOT NULL,
    version BIGINT NOT NULL,
    verifier VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    consumed BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (letter_id,version) REFERENCES letter_access(letter_id,version)
) ENGINE=InnoDB;

CREATE TABLE access_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    challenge_id CHAR(36) CHARACTER SET ascii NOT NULL,
    source_bucket BINARY(32) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    FOREIGN KEY (challenge_id) REFERENCES access_challenges(id),
    INDEX source_limit (source_bucket,occurred_at),
    INDEX challenge_limit (challenge_id,occurred_at)
) ENGINE=InnoDB;
