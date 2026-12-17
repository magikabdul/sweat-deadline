-- Challenges backend (roadmap step 3). Model and rules: docs/domain/challenges.md.
-- Progress values are stored in Garmin's base unit (metres, seconds, steps, counts).

-- One row per synchronisation attempt, also the failed ones: a failed read must stay visible
-- and never turn into "zero progress".
CREATE TABLE sync_run
(
    id             BIGSERIAL PRIMARY KEY,
    trigger        VARCHAR(16)              NOT NULL, -- SCHEDULED, STARTUP, MANUAL
    started_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at    TIMESTAMP WITH TIME ZONE,
    status         VARCHAR(16)              NOT NULL, -- RUNNING, OK, PARTIAL, FAILED
    badge_status   VARCHAR(16),                       -- OK, FAILED, SKIPPED: joined badge challenges read
    virtual_status VARCHAR(16),                       -- OK, FAILED, SKIPPED: joined virtual challenges read
    error_code     VARCHAR(32),                       -- GarminFailure or INTERNAL
    error          TEXT,                              -- short description, never a token or a payload
    challenges     INTEGER,                           -- joined challenges read
    snapshots      INTEGER                            -- snapshots written
);

CREATE INDEX sync_run_started_at_idx ON sync_run (started_at);

-- One row per joined Garmin challenge ever seen.
CREATE TABLE challenge
(
    id             BIGSERIAL PRIMARY KEY,
    source         VARCHAR(16)              NOT NULL, -- BADGE, VIRTUAL
    garmin_uuid    VARCHAR(64)              NOT NULL,
    name           TEXT                     NOT NULL,
    badge_key      TEXT,
    kind           VARCHAR(16)              NOT NULL, -- CUMULATIVE, ONE_TIME
    category_id    INTEGER,
    unit           VARCHAR(16)              NOT NULL, -- ChallengeUnit
    unit_id        INTEGER,                           -- raw badgeUnitId
    goal           NUMERIC(16, 3),                    -- null: no measurable goal
    start_date     DATE,                              -- null for virtual challenges
    end_date       DATE,
    state          VARCHAR(16)              NOT NULL, -- ACTIVE, ENDED, LEFT
    first_seen_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    joined_seen_at TIMESTAMP WITH TIME ZONE,          -- null: present at the first import, join date unknown
    last_seen_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    earned_at      TIMESTAMP,                         -- Garmin local time of reaching the goal
    closed_at      TIMESTAMP WITH TIME ZONE,          -- when the application saw it ended or left
    final_source   VARCHAR(16),                       -- COMPLETED, DETAIL, LAST_SNAPSHOT
    CONSTRAINT challenge_source_uuid_uk UNIQUE (source, garmin_uuid)
);

-- Progress of one challenge as read at one synchronisation.
CREATE TABLE challenge_snapshot
(
    id            BIGSERIAL PRIMARY KEY,
    challenge_id  BIGINT                   NOT NULL REFERENCES challenge (id) ON DELETE CASCADE,
    sync_run_id   BIGINT                   NOT NULL REFERENCES sync_run (id),
    synced_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    progress_date DATE                     NOT NULL, -- day the value belongs to, see docs/domain/challenges.md
    progress      NUMERIC(16, 3)           NOT NULL, -- Garmin's running total
    earned        BOOLEAN                  NOT NULL,
    closes_day    BOOLEAN                  NOT NULL, -- read at or after the evening run's time of its day, or a final value read later
    source        VARCHAR(16)              NOT NULL, -- LIST, COMPLETED, DETAIL
    CONSTRAINT challenge_snapshot_uk UNIQUE (challenge_id, synced_at)
);

CREATE INDEX challenge_snapshot_date_idx ON challenge_snapshot (challenge_id, progress_date, synced_at);

-- The Garmin token chain, one row. Tokens are encrypted with AES-GCM; expiries stay in clear
-- for scheduling and alerts.
CREATE TABLE garmin_token
(
    id                    SMALLINT PRIMARY KEY CHECK (id = 1),
    payload               BYTEA                    NOT NULL, -- 12-byte nonce followed by the AES-GCM ciphertext
    access_expires_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    refresh_expires_at    TIMESTAMP WITH TIME ZONE,          -- null until the first refresh tells it
    refreshed_at          TIMESTAMP WITH TIME ZONE,          -- null until the first refresh
    origin                VARCHAR(16)              NOT NULL, -- BOOTSTRAP, REFRESH
    bootstrap_fingerprint VARCHAR(64)              NOT NULL, -- SHA-256 of the imported refresh token
    login_required        BOOLEAN                  NOT NULL DEFAULT FALSE,
    login_required_reason VARCHAR(64),
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL
);
