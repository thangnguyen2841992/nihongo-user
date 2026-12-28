-- Cảnh giới tu luyện: 2 bảng mới, không sửa bảng cũ. Chạy lại nhiều lần được.

-- Cảnh giới của mỗi học viên. realm: 0 Luyện Khí, 1 Trúc Cơ, 2 Kết Đan, 3 Nguyên Anh, 4 Hóa Thần.
CREATE TABLE IF NOT EXISTS game_cultivation (
    user_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
    realm INT NOT NULL,
    best_percent INT NOT NULL,
    reached_by VARCHAR(16) NOT NULL,
    reached_at DATETIME(6) NOT NULL
);

-- Mỗi lần thiên kiếp hoặc thi vượt cấp: đề (kèm đáp án, không gửi xuống trình duyệt), câu trả lời và kết quả.
CREATE TABLE IF NOT EXISTS game_trial (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    trial_type VARCHAR(16) NOT NULL,
    target_realm INT NOT NULL,
    questions_json MEDIUMTEXT NOT NULL,
    answers_json MEDIUMTEXT NOT NULL,
    trial_day DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    deadline BIGINT NOT NULL,
    shown_at BIGINT NULL,
    finished_at DATETIME(6) NULL,
    passed BIT(1) NULL,
    placed INT NULL,
    KEY idx_game_trial_user (user_uuid, trial_type, trial_day)
);

-- Gỡ bỏ (nếu muốn quay lại bản cũ): DROP TABLE game_trial; DROP TABLE game_cultivation;
