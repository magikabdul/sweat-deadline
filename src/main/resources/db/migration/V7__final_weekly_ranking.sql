-- The weekly step ranking is settled on the day after the week (docs/domain/challenges.md, "Final result"):
-- when the owner's final place was recorded; null while the place is not final.
ALTER TABLE challenge
    ADD COLUMN ranking_final_at TIMESTAMPTZ;
