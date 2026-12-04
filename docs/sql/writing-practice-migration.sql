-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
-- "Luyện viết": short compositions and the AI's corrections.
CREATE TABLE IF NOT EXISTS writing_submission (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    course_id BIGINT NOT NULL,
    topic_id VARCHAR(32) NOT NULL,
    topic_title VARCHAR(200) NOT NULL,
    unit INT NULL,
    unit_name VARCHAR(255) NULL,
    level VARCHAR(8) NOT NULL,
    patterns VARCHAR(1000) NULL,
    text VARCHAR(2000) NOT NULL,
    score INT NOT NULL,
    result_json MEDIUMTEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    INDEX idx_writing_submission_owner (user_uuid, created_at),
    INDEX idx_writing_submission_course (user_uuid, course_id, created_at)
);
