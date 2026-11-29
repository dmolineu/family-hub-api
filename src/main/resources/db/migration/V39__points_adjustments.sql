-- A parent can give or take away points by hand, with their own PIN: a balance carried
-- over from another app, a bonus or a penalty. Each is an ADJUSTED line in the points
-- log (no chore linked; chore_title says "Points added" or "Points taken away"), so a
-- balance stays the sum of a member's lines.
ALTER TABLE chore_activity DROP CONSTRAINT ck_chore_activity_kind;
ALTER TABLE chore_activity ADD CONSTRAINT ck_chore_activity_kind
    CHECK (kind IN ('COMPLETED', 'APPROVED', 'REJECTED', 'UNCOMPLETED', 'REVERSED', 'REDEEMED', 'DECLINED',
                    'ADJUSTED'));
