-- Which Home strip tiles the wall shows (homelab repo OPEN-ITEMS, 12-14 batch item 3).
-- A script may send a tile hidden until a parent picks it in Settings (smart plugs: a
-- house can have many), and a parent's choice outlives the script's next push, which
-- replaces the tile rows themselves.

ALTER TABLE ext_widget ADD COLUMN default_visible BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE ext_widget_choice (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    source VARCHAR(40) NOT NULL,
    widget_key VARCHAR(40) NOT NULL,
    visible BOOLEAN NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_ext_widget_choice_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT uq_ext_widget_choice UNIQUE (family_id, source, widget_key)
);
