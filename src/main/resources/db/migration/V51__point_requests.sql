-- Kids can submit ad-hoc point requests (for tasks outside recurring chores); a parent
-- approves or declines them in Approvals with their PIN. Submitting, approving and
-- declining all write lines to chore_activity so the points log stays the one audit trail.
CREATE TABLE point_request (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    member_id UUID NOT NULL,
    points INTEGER NOT NULL,
    reason VARCHAR(100) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at TIMESTAMPTZ,
    decided_by_member_id UUID,
    decision_reason VARCHAR(200),
    CONSTRAINT fk_point_request_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_point_request_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT fk_point_request_decider
        FOREIGN KEY (decided_by_member_id) REFERENCES family_member(id) ON DELETE SET NULL,
    CONSTRAINT ck_point_request_points CHECK (points BETWEEN 1 AND 10000),
    CONSTRAINT ck_point_request_status CHECK (status IN ('PENDING', 'APPROVED', 'DECLINED', 'CANCELLED'))
);

CREATE INDEX idx_point_request_family_status ON point_request(family_id, status);

ALTER TABLE chore_activity ALTER COLUMN kind TYPE VARCHAR(24);
ALTER TABLE chore_activity DROP CONSTRAINT ck_chore_activity_kind;
ALTER TABLE chore_activity ADD CONSTRAINT ck_chore_activity_kind
    CHECK (kind IN ('COMPLETED', 'APPROVED', 'REJECTED', 'UNCOMPLETED', 'REVERSED', 'REDEEMED', 'DECLINED',
                    'ADJUSTED', 'GAMES', 'POINTS_REQUESTED', 'POINTS_APPROVED', 'POINTS_DECLINED'));
