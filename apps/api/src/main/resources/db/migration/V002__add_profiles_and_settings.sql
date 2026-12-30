CREATE TABLE user_profiles (
    user_id BIGINT NOT NULL PRIMARY KEY,
    public_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    avatar_key VARCHAR(512),
    bio TEXT,
    CONSTRAINT fk_profiles_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_settings (
    user_id BIGINT NOT NULL PRIMARY KEY,
    timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    lookup_opt_in BOOLEAN NOT NULL DEFAULT FALSE,
    default_visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    CONSTRAINT fk_settings_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO user_settings (user_id) SELECT id FROM users;
