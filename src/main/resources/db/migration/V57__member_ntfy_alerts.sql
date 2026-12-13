-- Per-member ntfy topic URL and toggle for phone push via ntfy app.
ALTER TABLE family_member
    ADD COLUMN IF NOT EXISTS ntfy_topic_url      VARCHAR(512),
    ADD COLUMN IF NOT EXISTS ntfy_alerts_enabled BOOLEAN NOT NULL DEFAULT FALSE;
