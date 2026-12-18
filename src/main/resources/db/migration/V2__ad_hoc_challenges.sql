-- The weekly ad-hoc step challenge is a third source of challenges (docs/domain/challenges.md, "Weekly step challenge").
-- challenge.source gets the value AD_HOC; the read of its list is reported like the other two.
ALTER TABLE sync_run
    ADD COLUMN ad_hoc_status VARCHAR(16); -- OK, FAILED, SKIPPED: ad-hoc step challenges read
