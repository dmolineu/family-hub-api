-- Places the family tracks on the Weather screen besides its default (user, 2026-12-11).
-- The default stays on family.weather_location/latitude/longitude, which the Home card
-- and the screensaver read; making a saved place the default swaps it with that one.
-- Adding, removing and swapping need a parent's PIN.
CREATE TABLE weather_place (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_weather_place_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE
);

CREATE INDEX idx_weather_place_family ON weather_place(family_id);
