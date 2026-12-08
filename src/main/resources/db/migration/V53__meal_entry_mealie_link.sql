-- A planned meal can point at a recipe in the family's Mealie recipe box, by Mealie's
-- recipe slug (e.g. 'fish-tacos'). FamilyHub keeps only the slug: the recipe itself
-- stays in Mealie, and the page address is built from the server's Mealie settings.
alter table meal_slot_entry add column mealie_slug varchar(200);
