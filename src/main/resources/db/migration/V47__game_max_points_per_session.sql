-- The most points a kid may spend on one game session (user, 2026-11-29: 2 to 15
-- points a session). Parents are not limited. Changeable by a parent in the settings.
ALTER TABLE game_settings ADD COLUMN max_points_per_session INTEGER NOT NULL DEFAULT 15;
ALTER TABLE game_settings ADD CONSTRAINT ck_game_settings_max_points
    CHECK (max_points_per_session BETWEEN 1 AND 1000);
