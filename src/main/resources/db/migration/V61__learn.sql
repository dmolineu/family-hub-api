-- Learn (plan PLAN-2026-12-13-learn-sites.md in the homelab repo): a parent-managed
-- list of fun and educational sites for the kids. Free by default; a parent may make it
-- cost points at Learn's own rate. A daily limit per kid (30 minutes unless changed),
-- counted apart from game time, so its sessions have their own table.

-- No row = the defaults below.
CREATE TABLE learn_settings (
    family_id UUID PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    costs_points BOOLEAN NOT NULL DEFAULT FALSE,
    points_per_block INTEGER NOT NULL DEFAULT 1,
    block_minutes INTEGER NOT NULL DEFAULT 5,
    daily_cap_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    daily_cap_minutes INTEGER NOT NULL DEFAULT 30,
    CONSTRAINT fk_learn_settings_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT ck_learn_settings_price CHECK (points_per_block BETWEEN 1 AND 100 AND block_minutes BETWEEN 1 AND 60),
    CONSTRAINT ck_learn_settings_cap CHECK (daily_cap_minutes BETWEEN 1 AND 600)
);

-- A kid's own daily limit, in place of the family's.
CREATE TABLE learn_member_limit (
    member_id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    daily_minutes INTEGER NOT NULL,
    CONSTRAINT fk_learn_member_limit_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_learn_member_limit_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT ck_learn_member_limit_minutes CHECK (daily_minutes BETWEEN 1 AND 600)
);

-- kind: LINK opens the site in its own window or tab; FRAME (inside the Hub) and NATIVE
-- (a Hub screen) are kept for later phases so they need no schema change.
CREATE TABLE learn_site (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    title VARCHAR(60) NOT NULL,
    url VARCHAR(500) NOT NULL,
    category VARCHAR(30),
    icon VARCHAR(16),
    kind VARCHAR(10) NOT NULL DEFAULT 'LINK',
    sort_order INTEGER NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_learn_site_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT ck_learn_site_kind CHECK (kind IN ('LINK', 'FRAME', 'NATIVE'))
);

CREATE INDEX idx_learn_site_family ON learn_site(family_id, sort_order);

-- Who sees a site; no rows = everyone.
CREATE TABLE learn_site_member (
    site_id UUID NOT NULL,
    member_id UUID NOT NULL,
    PRIMARY KEY (site_id, member_id),
    CONSTRAINT fk_learn_site_member_site FOREIGN KEY (site_id) REFERENCES learn_site(id) ON DELETE CASCADE,
    CONSTRAINT fk_learn_site_member_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE
);

CREATE TABLE learn_session (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    member_id UUID NOT NULL,
    -- Kept when the site is removed later, so the day's minutes still count.
    site_id UUID,
    site_title VARCHAR(60) NOT NULL,
    minutes INTEGER NOT NULL,
    points INTEGER NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    -- Set when someone stops early; the time still counts toward the day.
    ended_at TIMESTAMPTZ,
    CONSTRAINT fk_learn_session_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_learn_session_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT fk_learn_session_site FOREIGN KEY (site_id) REFERENCES learn_site(id) ON DELETE SET NULL
);

CREATE INDEX idx_learn_session_member_started ON learn_session(member_id, started_at);

-- A paid Learn session writes a LEARN line to the points log.
ALTER TABLE chore_activity DROP CONSTRAINT ck_chore_activity_kind;
ALTER TABLE chore_activity ADD CONSTRAINT ck_chore_activity_kind
    CHECK (kind IN ('COMPLETED', 'APPROVED', 'REJECTED', 'UNCOMPLETED', 'REVERSED', 'REDEEMED', 'DECLINED',
                    'ADJUSTED', 'GAMES', 'POINTS_REQUESTED', 'POINTS_APPROVED', 'POINTS_DECLINED', 'LEARN'));
