-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
-- Flashcard rounds: share of a lesson's cards the learner remembered the first time.
CREATE TABLE IF NOT EXISTS flashcard_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    course_id BIGINT NOT NULL,
    deck_id VARCHAR(40) NOT NULL,
    unit_number INT NOT NULL,
    total INT NOT NULL,
    remembered INT NOT NULL,
    percent INT NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    KEY idx_flashcard_owner_course (user_uuid, course_id, unit_number, submitted_at)
);
