-- Movie Night "ask for a movie" (homelab repo OPEN-ITEMS, 12-14 batch item 1). A kid's
-- ask waits here until a parent approves it with their PIN, which sends it to Seerr, or
-- declines it. A parent's ask goes to Seerr at once and is kept only as a record.

CREATE TABLE movie_ask (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    tmdb_id INTEGER NOT NULL,
    title VARCHAR(200) NOT NULL,
    year INTEGER,
    asked_by_member_id UUID,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    decided_at TIMESTAMPTZ,
    CONSTRAINT fk_movie_ask_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_movie_ask_member FOREIGN KEY (asked_by_member_id) REFERENCES family_member(id) ON DELETE SET NULL,
    CONSTRAINT ck_movie_ask_status CHECK (status IN ('WAITING', 'SENT', 'DECLINED'))
);

CREATE INDEX idx_movie_ask_family_created ON movie_ask (family_id, created_at DESC);
