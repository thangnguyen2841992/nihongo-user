-- MySQL/MariaDB: run against the nihongo-user schema when automatic schema update is disabled (production uses ddl-auto: validate).
-- Gamification: XP, daily quests, streak freezes, badges, weekly boss, leagues and 1-vs-1 duels.

-- XP rewards; the source key makes each reward happen once. Days with an event also keep the study streak.
CREATE TABLE IF NOT EXISTS game_xp_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    source_key VARCHAR(100) NOT NULL,
    kind VARCHAR(24) NOT NULL,
    xp INT NOT NULL,
    activity_date DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_game_xp_source UNIQUE (user_uuid, source_key),
    KEY idx_game_xp_user_day (user_uuid, activity_date),
    KEY idx_game_xp_day (activity_date, user_uuid)
);

-- Total XP, coins, streak freezes, worn cosmetics and friend code of each learner.
CREATE TABLE IF NOT EXISTS game_profile (
    user_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
    total_xp BIGINT NOT NULL,
    freezes INT NOT NULL,
    freeze_earned_on DATE NULL,
    coins BIGINT NOT NULL DEFAULT 0,
    equipped_frame VARCHAR(32) NULL,
    equipped_title VARCHAR(32) NULL,
    friend_code VARCHAR(8) NULL,
    email VARCHAR(255) NULL,
    CONSTRAINT uk_game_profile_friend_code UNIQUE (friend_code)
);

-- Study e-mails (weekly report, streak reminder) waiting to be published to Kafka topic study.events.v1.
CREATE TABLE IF NOT EXISTS game_report_outbox (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL,
    payload TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    published_at DATETIME(6) NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL,
    claimed_until DATETIME(6) NULL,
    KEY idx_game_report_outbox_due (published_at, next_attempt_at)
);

CREATE TABLE IF NOT EXISTS game_badge (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    badge_code VARCHAR(32) NOT NULL,
    earned_at DATETIME(6) NOT NULL,
    seen BIT(1) NOT NULL,
    CONSTRAINT uk_game_badge UNIQUE (user_uuid, badge_code)
);

-- One weekly boss per learner and week (weeks start on Monday).
CREATE TABLE IF NOT EXISTS game_boss_battle (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    week_start DATE NOT NULL,
    max_hp INT NOT NULL,
    damage INT NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    defeated_at DATETIME(6) NULL,
    CONSTRAINT uk_game_boss_week UNIQUE (user_uuid, week_start)
);

-- Weekly league groups.
CREATE TABLE IF NOT EXISTS game_league_member (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    week_start DATE NOT NULL,
    user_uuid VARCHAR(36) NOT NULL,
    tier INT NOT NULL,
    group_no INT NOT NULL,
    previous_outcome VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_game_league_week_user UNIQUE (week_start, user_uuid),
    KEY idx_game_league_group (week_start, tier, group_no)
);

-- 1-vs-1 duels; the code is cleared once the duel starts, so it can be reused later.
CREATE TABLE IF NOT EXISTS game_duel (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    code VARCHAR(8) NULL,
    course_id BIGINT NOT NULL,
    game_mode VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    questions_json MEDIUMTEXT NOT NULL,
    creator_uuid VARCHAR(36) NOT NULL,
    creator_position INT NOT NULL,
    creator_shown_at BIGINT NULL,
    creator_score INT NOT NULL,
    creator_correct INT NOT NULL,
    opponent_uuid VARCHAR(36) NULL,
    opponent_position INT NOT NULL,
    opponent_shown_at BIGINT NULL,
    opponent_score INT NOT NULL,
    opponent_correct INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    starts_at BIGINT NULL,
    finished_at DATETIME(6) NULL,
    winner_uuid VARCHAR(36) NULL,
    invited_uuid VARCHAR(36) NULL,
    CONSTRAINT uk_game_duel_code UNIQUE (code),
    KEY idx_game_duel_creator (creator_uuid, created_at),
    KEY idx_game_duel_opponent (opponent_uuid, created_at),
    KEY idx_game_duel_invited (invited_uuid, status)
);

-- Shop items bought with coins.
CREATE TABLE IF NOT EXISTS game_cosmetic (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_uuid VARCHAR(36) NOT NULL,
    item_code VARCHAR(32) NOT NULL,
    price INT NOT NULL,
    purchased_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_game_cosmetic UNIQUE (user_uuid, item_code)
);

-- Friend requests and friendships.
CREATE TABLE IF NOT EXISTS game_friendship (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    requester_uuid VARCHAR(36) NOT NULL,
    addressee_uuid VARCHAR(36) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    accepted_at DATETIME(6) NULL,
    CONSTRAINT uk_game_friendship UNIQUE (requester_uuid, addressee_uuid),
    KEY idx_game_friendship_addressee (addressee_uuid, status)
);

-- Upgrade of a database that already ran the first version of this script (MariaDB 10.0.2+ syntax).
ALTER TABLE game_profile ADD COLUMN IF NOT EXISTS coins BIGINT NOT NULL DEFAULT 0;
ALTER TABLE game_profile ADD COLUMN IF NOT EXISTS equipped_frame VARCHAR(32) NULL;
ALTER TABLE game_profile ADD COLUMN IF NOT EXISTS equipped_title VARCHAR(32) NULL;
ALTER TABLE game_profile ADD COLUMN IF NOT EXISTS friend_code VARCHAR(8) NULL;
ALTER TABLE game_profile ADD COLUMN IF NOT EXISTS email VARCHAR(255) NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_game_profile_friend_code ON game_profile (friend_code);
ALTER TABLE game_duel ADD COLUMN IF NOT EXISTS invited_uuid VARCHAR(36) NULL;
CREATE INDEX IF NOT EXISTS idx_game_duel_invited ON game_duel (invited_uuid, status);
-- Coins start at the XP earned so far, so existing learners can shop right away (run once).
UPDATE game_profile SET coins = total_xp WHERE coins = 0 AND total_xp > 0;
