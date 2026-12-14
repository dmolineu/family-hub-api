-- Extension API (homelab repo plan PLAN-2026-12-13-phase5.md, step 3): home-lab scripts
-- holding an AUTOMATION device token push status tiles (pool pump, UPS) and notices for the
-- wall's Home strip. Both expire on their own, so a script that stops sending never leaves
-- a stale "pump running" on the wall.

CREATE TABLE ext_widget (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    source VARCHAR(40) NOT NULL,
    widget_key VARCHAR(40) NOT NULL,
    title VARCHAR(40) NOT NULL,
    value VARCHAR(60) NOT NULL,
    detail VARCHAR(120),
    icon VARCHAR(20) NOT NULL,
    tone VARCHAR(10) NOT NULL,
    -- Order within the source, as the script sent them.
    sort_order INTEGER NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_ext_widget_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT uq_ext_widget UNIQUE (family_id, source, widget_key)
);

CREATE TABLE ext_notice (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    source VARCHAR(40) NOT NULL,
    notice_key VARCHAR(40) NOT NULL,
    title VARCHAR(80) NOT NULL,
    body VARCHAR(280),
    -- 'high' pushes to parents when it first appears; 'normal' only shows on the wall.
    severity VARCHAR(10) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_ext_notice_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT uq_ext_notice UNIQUE (family_id, source, notice_key)
);
