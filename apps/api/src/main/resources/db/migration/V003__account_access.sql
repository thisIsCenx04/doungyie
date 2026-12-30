CREATE TABLE account_credentials (
    user_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) COLLATE utf8mb4_0900_bin NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE account_tokens (
    token_hash BINARY(32) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    purpose ENUM('VERIFY', 'RESET', 'SESSION') NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id),
    INDEX by_account (user_id, purpose),
    INDEX by_expiry (expires_at)
) ENGINE=InnoDB;
