-- Track K: revocable per-device opaque tokens and TV-style wall pairing codes.
CREATE TABLE IF NOT EXISTS device_token (
    id          UUID PRIMARY KEY,
    family_id   UUID         NOT NULL REFERENCES family(id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    device_type VARCHAR(20)  NOT NULL,
    token_hash  VARCHAR(128) NOT NULL UNIQUE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMP WITH TIME ZONE,
    revoked_at  TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_device_token_family ON device_token(family_id);
CREATE INDEX IF NOT EXISTS idx_device_token_hash ON device_token(token_hash);

CREATE TABLE IF NOT EXISTS pairing_code (
    id           UUID PRIMARY KEY,
    code         VARCHAR(16)  NOT NULL UNIQUE,
    device_name  VARCHAR(120) NOT NULL,
    device_type  VARCHAR(20)  NOT NULL,
    family_id    UUID         REFERENCES family(id) ON DELETE CASCADE,
    issued_token TEXT,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    expires_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    approved_at  TIMESTAMP WITH TIME ZONE,
    claimed_at   TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_pairing_code_code ON pairing_code(code);
