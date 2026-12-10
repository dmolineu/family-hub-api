-- Relatives and friends who have no profile, kept only for their birthdays (user,
-- 2026-12-10): the screensaver, the home card and the calendar show them next to the
-- members' birthdays. Anyone in the family may add or change one.
CREATE TABLE birthday_contact (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    name VARCHAR(60) NOT NULL,
    birth_month INTEGER NOT NULL,
    birth_day INTEGER NOT NULL,
    birth_year INTEGER,
    avatar_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_birthday_contact_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE
);

CREATE INDEX idx_birthday_contact_family ON birthday_contact(family_id);
