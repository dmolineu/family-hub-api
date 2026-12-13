-- Per-member alert delivery preferences and Web Push (VAPID) subscriptions.
ALTER TABLE family_member
    ADD COLUMN IF NOT EXISTS email_alerts_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS push_alerts_enabled  BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS push_subscription (
    id           UUID PRIMARY KEY,
    family_id    UUID         NOT NULL REFERENCES family(id) ON DELETE CASCADE,
    member_id    UUID         REFERENCES family_member(id) ON DELETE CASCADE,
    endpoint     TEXT         NOT NULL UNIQUE,
    p256dh       VARCHAR(512) NOT NULL,
    auth         VARCHAR(255) NOT NULL,
    device_label VARCHAR(120),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_push_subscription_family ON push_subscription(family_id);
CREATE INDEX IF NOT EXISTS idx_push_subscription_member ON push_subscription(member_id);
