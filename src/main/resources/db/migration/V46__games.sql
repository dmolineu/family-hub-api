-- Games paid for with chore points (plan PLAN-2026-11-29-games.md). A family's settings
-- (no row = the defaults: on, 1 point per 3 minutes, no limits) and the sessions bought.
-- Buying writes a GAMES line to the points log, which stays the one record of points.
CREATE TABLE game_settings (
    family_id UUID PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    points_per_block INTEGER NOT NULL DEFAULT 1,
    block_minutes INTEGER NOT NULL DEFAULT 3,
    allowed_hours_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    allowed_from TIME,
    allowed_until TIME,
    daily_cap_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    daily_cap_minutes INTEGER,
    chores_first BOOLEAN NOT NULL DEFAULT FALSE,
    pin_to_start BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_game_settings_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT ck_game_settings_price CHECK (points_per_block BETWEEN 1 AND 100 AND block_minutes BETWEEN 1 AND 60),
    CONSTRAINT ck_game_settings_cap CHECK (daily_cap_minutes IS NULL OR daily_cap_minutes BETWEEN 1 AND 600)
);

CREATE TABLE game_session (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    member_id UUID NOT NULL,
    minutes INTEGER NOT NULL,
    points INTEGER NOT NULL,
    game VARCHAR(40),
    started_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    -- Set when someone quits early; the time is not refunded.
    ended_at TIMESTAMPTZ,
    CONSTRAINT fk_game_session_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_game_session_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE
);

CREATE INDEX idx_game_session_member_started ON game_session(member_id, started_at);

ALTER TABLE chore_activity DROP CONSTRAINT ck_chore_activity_kind;
ALTER TABLE chore_activity ADD CONSTRAINT ck_chore_activity_kind
    CHECK (kind IN ('COMPLETED', 'APPROVED', 'REJECTED', 'UNCOMPLETED', 'REVERSED', 'REDEEMED', 'DECLINED',
                    'ADJUSTED', 'GAMES'));
