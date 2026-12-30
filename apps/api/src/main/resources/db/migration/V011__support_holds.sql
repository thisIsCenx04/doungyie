CREATE TABLE support_operators (
    user_id BIGINT PRIMARY KEY,
    FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB;

CREATE TABLE delivery_reports (
    id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
    letter_id BIGINT NOT NULL UNIQUE,
    source ENUM('OWNER','READER') NOT NULL,
    reported_at DATETIME(6) NOT NULL,
    paused_by BIGINT,
    paused_at DATETIME(6),
    FOREIGN KEY (letter_id) REFERENCES letters(id),
    FOREIGN KEY (paused_by) REFERENCES users(id),
    INDEX pending_reports(paused_at,reported_at),
    INDEX operator_limit(paused_by,paused_at)
) ENGINE=InnoDB;
