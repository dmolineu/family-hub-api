-- Phase 4: Event countdowns, 1-tap wall avatar polls, finger-drawn wall notes, and photo slideshow hiding.
CREATE TABLE IF NOT EXISTS event_countdown (
    id          UUID PRIMARY KEY,
    family_id   UUID         NOT NULL REFERENCES family(id) ON DELETE CASCADE,
    event_key   VARCHAR(255) NOT NULL,
    title       VARCHAR(255) NOT NULL,
    target_date DATE         NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (family_id, event_key)
);
CREATE INDEX IF NOT EXISTS idx_event_countdown_family ON event_countdown(family_id, target_date);

CREATE TABLE IF NOT EXISTS family_poll (
    id           UUID PRIMARY KEY,
    family_id    UUID         NOT NULL REFERENCES family(id) ON DELETE CASCADE,
    question     VARCHAR(200) NOT NULL,
    options_json TEXT         NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    closed_at    TIMESTAMP WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS idx_family_poll_family ON family_poll(family_id);

CREATE TABLE IF NOT EXISTS family_poll_vote (
    id           UUID PRIMARY KEY,
    poll_id      UUID    NOT NULL REFERENCES family_poll(id) ON DELETE CASCADE,
    member_id    UUID    NOT NULL REFERENCES family_member(id) ON DELETE CASCADE,
    option_index INT     NOT NULL,
    voted_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (poll_id, member_id)
);

ALTER TABLE wall_message
    ADD COLUMN IF NOT EXISTS drawing_data_url TEXT;

ALTER TABLE family_photo
    ADD COLUMN IF NOT EXISTS hidden_from_slideshow BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE folder_photo
    ADD COLUMN IF NOT EXISTS hidden_from_slideshow BOOLEAN NOT NULL DEFAULT FALSE;
