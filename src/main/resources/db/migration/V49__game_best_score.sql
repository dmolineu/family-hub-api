-- The family leaderboard (plan PLAN-2026-12-01-touch-games.md): each member's best
-- score per game, and only the best. A score is sent by the game during the session
-- that paid for it, so the server trusts the browser's number; it is a family game, not
-- a contest with prizes.
CREATE TABLE game_best_score (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    member_id UUID NOT NULL,
    game VARCHAR(40) NOT NULL,
    score INTEGER NOT NULL,
    achieved_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_game_best_score_member_game UNIQUE (member_id, game),
    CONSTRAINT ck_game_best_score_score CHECK (score BETWEEN 0 AND 1000000),
    CONSTRAINT fk_game_best_score_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_game_best_score_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE
);

CREATE INDEX idx_game_best_score_family_game ON game_best_score(family_id, game);
