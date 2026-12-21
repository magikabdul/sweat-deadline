-- Reminder about Garmin badge challenges the owner has not joined (docs/domain/challenges.md, "Available challenges").
-- Their own table: such a challenge has no progress and is not tracked; when the owner joins it, it appears in the
-- joined list and becomes a row of `challenge`.
CREATE TABLE available_challenge
(
    id            BIGSERIAL PRIMARY KEY,
    garmin_uuid   VARCHAR(64)              NOT NULL UNIQUE,
    name          TEXT                     NOT NULL,
    badge_key     TEXT,
    category_id   INTEGER,
    unit          VARCHAR(16)              NOT NULL, -- ChallengeUnit
    unit_id       INTEGER,                           -- raw badgeUnitId
    goal          NUMERIC(16, 3),                    -- null: no measurable goal
    start_date    DATE,
    end_date      DATE,
    listed        BOOLEAN                  NOT NULL, -- listed by the latest successful read
    first_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    hidden_at     TIMESTAMP WITH TIME ZONE           -- "not interested": hidden for good, until restored
);

-- The read of this list is recorded like the other sources, for the Garmin health warning and the read interval.
ALTER TABLE sync_run
    ADD COLUMN available_status     VARCHAR(16),
    ADD COLUMN available_error_code VARCHAR(40);
