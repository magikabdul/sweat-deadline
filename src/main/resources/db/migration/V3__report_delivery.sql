-- One row per day of the morning e-mail: the primary key is what keeps sending to once a day.
CREATE TABLE report_delivery (
    report_date  DATE PRIMARY KEY,
    status       VARCHAR(16) NOT NULL,
    trigger      VARCHAR(16) NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL,
    sent_at      TIMESTAMPTZ,
    stale        BOOLEAN,
    error_code   VARCHAR(32)
);
