-- A reward can be offered to chosen members only (Skylight shows each person their own
-- rewards, so a "Parent Date" never appears on a kid's list). No rows = everyone. A
-- reward also gets an optional icon: one emoji, which kids who can't read yet go by.
ALTER TABLE reward ADD COLUMN icon VARCHAR(16);

CREATE TABLE reward_member (
    reward_id UUID NOT NULL,
    member_id UUID NOT NULL,
    PRIMARY KEY (reward_id, member_id),
    CONSTRAINT fk_reward_member_reward FOREIGN KEY (reward_id) REFERENCES reward(id) ON DELETE CASCADE,
    CONSTRAINT fk_reward_member_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE
);

CREATE INDEX idx_reward_member_member ON reward_member(member_id);
