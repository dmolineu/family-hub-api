-- A member can wear a hat over their picture, Skylight-style: one of the hats the app
-- draws (party, crown, santa, witch, bunny, beanie, cowboy, pirate), or none. The set
-- lives in the app (MemberHats), not in a check, so a new hat needs no migration.
ALTER TABLE family_member ADD COLUMN hat VARCHAR(20);
