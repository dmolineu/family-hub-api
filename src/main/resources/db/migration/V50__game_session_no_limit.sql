-- A parent may play with no time limit (user, 2026-12-01): such a session has no end time
-- and runs until someone stops it. Kids' sessions always have one.
ALTER TABLE game_session ALTER COLUMN ends_at DROP NOT NULL;
