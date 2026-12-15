-- Adding time when a game's time runs out (user, 2026-12-14): on unless a parent
-- switches it off in the game settings; off, a game simply ends at its time.
ALTER TABLE game_settings ADD COLUMN add_time_enabled BOOLEAN NOT NULL DEFAULT TRUE;
