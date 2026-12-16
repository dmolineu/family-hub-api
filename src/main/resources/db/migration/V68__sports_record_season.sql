-- Season records on the Sports page (2026-12-16): the season whose win-loss record a game
-- counts toward, named for the year it starts. Null for a game that counts toward none,
-- such as an NFL or MLB playoff game.
ALTER TABLE sports_game ADD COLUMN record_season INTEGER;

-- Teams followed before the first sync reached back to the season's start have only part
-- of it in the cache. A team with no sync time is read again from the season's start
-- within minutes of the server starting.
UPDATE followed_team SET last_synced_at = NULL;
