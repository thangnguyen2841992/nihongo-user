-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
CREATE TABLE IF NOT EXISTS word_game_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    course_id BIGINT NOT NULL,
    content_id VARCHAR(40) NOT NULL,
    game_mode VARCHAR(16) NOT NULL,
    total INT NOT NULL,
    correct INT NOT NULL,
    score INT NOT NULL,
    max_combo INT NOT NULL,
    average_ms INT NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    KEY idx_word_game_owner_course (user_uuid, course_id, game_mode, submitted_at)
);

-- Rounds being played: the server keeps the questions and their answers and times each answer itself.
CREATE TABLE IF NOT EXISTS word_game_session (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    course_id BIGINT NOT NULL,
    game_mode VARCHAR(16) NOT NULL,
    content_id VARCHAR(40) NOT NULL,
    questions_json MEDIUMTEXT NOT NULL,
    answers_json MEDIUMTEXT NOT NULL,
    position INT NOT NULL,
    shown_at BIGINT NULL,
    score INT NOT NULL,
    streak INT NOT NULL,
    max_combo INT NOT NULL,
    correct INT NOT NULL,
    total_ms BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    attempt_id BIGINT NULL,
    KEY idx_word_game_session_owner (user_uuid, created_at)
);

-- Weekly leaderboard: best score per player of a course and mode since Monday.
CREATE INDEX IF NOT EXISTS idx_word_game_ranking ON word_game_attempt (course_id, game_mode, submitted_at, user_uuid, score);
