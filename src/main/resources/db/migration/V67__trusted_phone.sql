-- A parent's own phone: after one typed PIN it gets its parent passes without a PIN,
-- for everything but system changes and deleting photos (user, 2026-12-14). Only the
-- secret's hash is kept; removing the row cuts the phone off.
CREATE TABLE trusted_phone (
    id           UUID PRIMARY KEY,
    family_id    UUID         NOT NULL REFERENCES family(id) ON DELETE CASCADE,
    member_id    UUID         NOT NULL REFERENCES family_member(id) ON DELETE CASCADE,
    label        VARCHAR(80)  NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    last_used_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_trusted_phone_family ON trusted_phone(family_id);
CREATE INDEX idx_trusted_phone_member ON trusted_phone(member_id);
