-- The weekly step challenge is judged by the podium, not by its step count (docs/domain/challenges.md,
-- "Weekly step challenge"): the owner's place and one total to measure against, nothing that names another player.
ALTER TABLE challenge
    ADD COLUMN ranking        INTEGER,       -- the owner's place at the latest read; null: not a ranking
    ADD COLUMN rival_progress NUMERIC(16,3); -- third highest total of the others; null with fewer than three
