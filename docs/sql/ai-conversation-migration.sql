-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
-- "Luyện hội thoại với AI": role-play conversations and their lines.
CREATE TABLE IF NOT EXISTS ai_conversation (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    course_id BIGINT NOT NULL,
    scenario VARCHAR(32) NOT NULL,
    unit INT NULL,
    unit_name VARCHAR(255) NULL,
    level VARCHAR(8) NOT NULL,
    status VARCHAR(16) NOT NULL,
    learner_turns INT NOT NULL,
    hint_count INT NOT NULL,
    goal_reached BIT(1) NOT NULL,
    summary_json MEDIUMTEXT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    INDEX idx_ai_conversation_owner (user_uuid, created_at)
);
CREATE TABLE IF NOT EXISTS ai_conversation_turn (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    conversation_id VARCHAR(36) NOT NULL,
    user_uuid VARCHAR(36) NOT NULL,
    seq INT NOT NULL,
    role VARCHAR(8) NOT NULL,
    text VARCHAR(1000) NOT NULL,
    translation VARCHAR(1000) NULL,
    feedback_json MEDIUMTEXT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_ai_conversation_turn_seq UNIQUE (conversation_id, seq),
    INDEX idx_ai_conversation_turn_usage (user_uuid, role, created_at),
    CONSTRAINT fk_ai_conversation_turn_conversation FOREIGN KEY (conversation_id) REFERENCES ai_conversation (id) ON DELETE CASCADE
);
