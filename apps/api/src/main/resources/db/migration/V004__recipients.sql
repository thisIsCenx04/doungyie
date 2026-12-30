CREATE TABLE recipients (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    alias VARCHAR(100) NOT NULL,
    contact_ref CHAR(36) CHARACTER SET ascii NOT NULL UNIQUE,
    encrypted_contact VARBINARY(1100) NOT NULL,
    channel ENUM('EMAIL') NOT NULL DEFAULT 'EMAIL',
    UNIQUE (owner_id, id),
    FOREIGN KEY (owner_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
