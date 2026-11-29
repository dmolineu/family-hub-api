-- Three things chores carried over from Skylight need:
--  * AFTER_DONE chores come back a set number of days after they were last done (a
--    shower every 2 days); repeat_every_days holds the gap and only they have one.
--  * time_of_day says when in the day a chore is meant to be done; the board groups a
--    person's chores into morning, afternoon, evening and any time.
--  * icon is one emoji shown beside the title.
ALTER TABLE chore_template ADD COLUMN repeat_every_days INTEGER;
ALTER TABLE chore_template ADD COLUMN time_of_day TIME;
ALTER TABLE chore_template ADD COLUMN icon VARCHAR(16);
ALTER TABLE chore_template ADD CONSTRAINT ck_chore_template_repeat_every_days
    CHECK ((cadence = 'AFTER_DONE' AND repeat_every_days BETWEEN 1 AND 60)
        OR (cadence <> 'AFTER_DONE' AND repeat_every_days IS NULL));
