CREATE TABLE letter_activity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    letter_suffix CHAR(8) CHARACTER SET ascii NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    INDEX owner_history (owner_id, id),
    FOREIGN KEY (owner_id) REFERENCES users(id)
) ENGINE=InnoDB;
