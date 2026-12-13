-- The live-game overlay (2026-12-13): a game's "Final" card stays about 30 minutes,
-- counted from when the server first saw it final (no source reports an end time);
-- the game clock and a few short situation lines ("2 outs", "Bonus: CHI") as the
-- provider gave them, only while the game is live.
ALTER TABLE sports_game ADD COLUMN final_at TIMESTAMPTZ;
ALTER TABLE sports_game ADD COLUMN clock VARCHAR(10);
-- One line per entry, like broadcasts.
ALTER TABLE sports_game ADD COLUMN situation VARCHAR(200);
