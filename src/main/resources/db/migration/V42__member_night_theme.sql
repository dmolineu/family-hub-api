-- A member's own look can change with the sun: theme is their daytime look and
-- night_theme their night look (same forms: builtin:<id> or pack:<name>). Null means
-- their day look stays on at night.
ALTER TABLE family_member ADD COLUMN night_theme VARCHAR(100);
