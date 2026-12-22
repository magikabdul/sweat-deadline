-- Streaks and badges that are not challenges (docs/domain/badges.md): the badges with a target the owner may follow,
-- read from the Garmin badge lists once a day. The owner chooses which ones to track; only those go into the morning
-- e-mail.
CREATE TABLE badge
(
    id               BIGSERIAL PRIMARY KEY,
    garmin_badge_id  BIGINT                   NOT NULL UNIQUE,
    badge_key        TEXT,
    name             TEXT                     NOT NULL,
    category_id      INTEGER,
    unit             VARCHAR(16)              NOT NULL, -- ChallengeUnit
    unit_id          INTEGER,                           -- raw badgeUnitId
    target           NUMERIC(16, 3)           NOT NULL,
    progress         NUMERIC(16, 3),                    -- null: not known, an earned badge is read only while tracked
    progress_read_at TIMESTAMP WITH TIME ZONE,          -- when the progress was read
    repeatable       BOOLEAN                  NOT NULL,
    earned_number    INTEGER                  NOT NULL, -- how many times it was earned
    earned_date      DATE,                              -- latest earning
    listed           BOOLEAN                  NOT NULL, -- listed by the latest successful read
    first_seen_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    tracked_at       TIMESTAMP WITH TIME ZONE,          -- the owner follows it: progress is read and e-mailed
    hidden_at        TIMESTAMP WITH TIME ZONE           -- "not interested": hidden for good, until restored
);

-- The read of the badge lists is recorded like the other sources, for the Garmin health warning and the read interval.
ALTER TABLE sync_run
    ADD COLUMN badge_progress_status     VARCHAR(16),
    ADD COLUMN badge_progress_error_code VARCHAR(40);
