-- Garmin health warning (docs/domain/challenges.md, "Garmin health"): the failure of each list read, so a run that
-- read one list and failed on another still says which one failed and why. Null: the list did not fail (or the run
-- predates this migration, then the run's own error_code is the best knowledge).
ALTER TABLE sync_run
    ADD COLUMN badge_error_code   VARCHAR(40),
    ADD COLUMN virtual_error_code VARCHAR(40),
    ADD COLUMN ad_hoc_error_code  VARCHAR(40);
