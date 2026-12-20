-- Refresh on change (docs/domain/challenges.md, "Automatic refresh"): each run remembers when the watch had last
-- uploaded to Garmin, and how many challenges showed a different reading than before.
ALTER TABLE sync_run
    ADD COLUMN watch_uploaded_at TIMESTAMP WITH TIME ZONE, -- null: not known
    ADD COLUMN changed           INTEGER;                  -- challenges whose progress or earned flag changed
