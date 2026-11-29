-- Short typed messages for the wall ("Dinner in 10 minutes!"), Skylight's Messages.
-- The wall shows each one and reads it aloud once; it stays until dismissed or a day
-- has passed (the service filters by created_at; old rows are harmless).
CREATE TABLE wall_message (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    text VARCHAR(280) NOT NULL,
    from_member_id UUID,
    from_name VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    dismissed_at TIMESTAMPTZ,
    CONSTRAINT fk_wall_message_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_wall_message_from FOREIGN KEY (from_member_id) REFERENCES family_member(id) ON DELETE SET NULL
);

CREATE INDEX idx_wall_message_family_created ON wall_message(family_id, created_at DESC);
