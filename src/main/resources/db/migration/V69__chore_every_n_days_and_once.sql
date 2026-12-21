-- Two more ways for a chore to come round:
--  * EVERY_N_DAYS is due every repeat_every_days days counted from active_from (every
--    other day stays on the same days even when one is missed, unlike AFTER_DONE).
--  * ONCE is a one-off job, due from active_from until first done; it takes no gap.
-- Both fit cadence VARCHAR(20); only the gap check has to learn EVERY_N_DAYS.
ALTER TABLE chore_template DROP CONSTRAINT ck_chore_template_repeat_every_days;
ALTER TABLE chore_template ADD CONSTRAINT ck_chore_template_repeat_every_days
    CHECK ((cadence IN ('AFTER_DONE', 'EVERY_N_DAYS') AND repeat_every_days BETWEEN 1 AND 60)
        OR (cadence NOT IN ('AFTER_DONE', 'EVERY_N_DAYS') AND repeat_every_days IS NULL));
