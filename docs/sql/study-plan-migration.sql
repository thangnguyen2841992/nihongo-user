-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
-- "Mục tiêu hôm nay": lessons to finish today and the finish-by time (Vietnam time).
CREATE TABLE IF NOT EXISTS study_plan (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    plan_date DATE NOT NULL,
    deadline_time TIME NOT NULL,
    remind_minutes INT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_study_plan_day UNIQUE (user_uuid, plan_date)
);
CREATE TABLE IF NOT EXISTS study_plan_lesson (
    plan_id BIGINT NOT NULL,
    position INT NOT NULL,
    lesson_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    book_id BIGINT NULL,
    level_id BIGINT NULL,
    lesson_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (plan_id, position),
    CONSTRAINT fk_study_plan_lesson_plan FOREIGN KEY (plan_id) REFERENCES study_plan (id) ON DELETE CASCADE
);
