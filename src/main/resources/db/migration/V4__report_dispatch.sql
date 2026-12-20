-- One row per day and kind of report (morning, evening): the unique key is what keeps sending to once a day.
-- report_delivery stays for now, so that the previous version still runs after a rollback; drop it later.
CREATE TABLE report_dispatch (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_date  DATE        NOT NULL,
    kind         VARCHAR(16) NOT NULL,
    status       VARCHAR(16) NOT NULL,
    trigger      VARCHAR(16) NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL,
    sent_at      TIMESTAMPTZ,
    stale        BOOLEAN,
    error_code   VARCHAR(32),
    attempts     INTEGER     NOT NULL,
    UNIQUE (report_date, kind)
);

INSERT INTO report_dispatch (report_date, kind, status, trigger, attempted_at, sent_at, stale, error_code, attempts)
SELECT report_date, 'MORNING', status, trigger, attempted_at, sent_at, stale, error_code, 1
FROM report_delivery;
