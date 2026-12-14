-- Flashcards inside Learn (homelab repo plan PLAN-2026-12-13-phase5.md, step 2): decks a
-- parent makes or adds from the starter list, shared or for one member; each member's own
-- spaced-repetition progress per card (FSRS); a log of reviews for the day's count and
-- Learn minutes; and one award per member, deck and day.

CREATE TABLE flashcard_deck (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    title VARCHAR(80) NOT NULL,
    subject VARCHAR(40),
    -- Null: shared by everyone.
    member_id UUID,
    points_per_session INTEGER NOT NULL DEFAULT 5,
    -- The starter it came from, if any (kept for display only).
    starter_key VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_flashcard_deck_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_deck_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT ck_flashcard_deck_points CHECK (points_per_session BETWEEN 0 AND 100)
);

CREATE INDEX idx_flashcard_deck_family ON flashcard_deck(family_id, created_at);

CREATE TABLE flashcard (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    deck_id UUID NOT NULL,
    front VARCHAR(200) NOT NULL,
    back VARCHAR(400) NOT NULL,
    sort_order INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_flashcard_deck FOREIGN KEY (deck_id) REFERENCES flashcard_deck(id) ON DELETE CASCADE
);

CREATE INDEX idx_flashcard_deck_order ON flashcard(deck_id, sort_order);

CREATE TABLE flashcard_progress (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    card_id UUID NOT NULL,
    deck_id UUID NOT NULL,
    member_id UUID NOT NULL,
    stability DOUBLE PRECISION NOT NULL,
    difficulty DOUBLE PRECISION NOT NULL,
    reps INTEGER NOT NULL,
    lapses INTEGER NOT NULL,
    due_at TIMESTAMPTZ NOT NULL,
    first_reviewed_at TIMESTAMPTZ NOT NULL,
    last_reviewed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_flashcard_progress UNIQUE (card_id, member_id),
    CONSTRAINT fk_flashcard_progress_card FOREIGN KEY (card_id) REFERENCES flashcard(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_progress_deck FOREIGN KEY (deck_id) REFERENCES flashcard_deck(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_progress_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE
);

CREATE INDEX idx_flashcard_progress_due ON flashcard_progress(member_id, deck_id, due_at);

CREATE TABLE flashcard_review (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    member_id UUID NOT NULL,
    deck_id UUID NOT NULL,
    card_id UUID,
    rating VARCHAR(5) NOT NULL,
    -- Time on the card, capped at a minute when counted as Learn time.
    elapsed_ms INTEGER NOT NULL,
    reviewed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_flashcard_review_family FOREIGN KEY (family_id) REFERENCES family(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_review_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_review_deck FOREIGN KEY (deck_id) REFERENCES flashcard_deck(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_review_card FOREIGN KEY (card_id) REFERENCES flashcard(id) ON DELETE SET NULL,
    CONSTRAINT ck_flashcard_review_rating CHECK (rating IN ('AGAIN', 'HARD', 'GOOD', 'EASY')),
    CONSTRAINT ck_flashcard_review_elapsed CHECK (elapsed_ms >= 0)
);

CREATE INDEX idx_flashcard_review_member_time ON flashcard_review(member_id, reviewed_at);

-- One award per member, deck and family day.
CREATE TABLE flashcard_award (
    member_id UUID NOT NULL,
    deck_id UUID NOT NULL,
    award_day DATE NOT NULL,
    points INTEGER NOT NULL,
    awarded_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (member_id, deck_id, award_day),
    CONSTRAINT fk_flashcard_award_member FOREIGN KEY (member_id) REFERENCES family_member(id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_award_deck FOREIGN KEY (deck_id) REFERENCES flashcard_deck(id) ON DELETE CASCADE
);

-- An award writes a FLASHCARDS line to the points log.
ALTER TABLE chore_activity DROP CONSTRAINT ck_chore_activity_kind;
ALTER TABLE chore_activity ADD CONSTRAINT ck_chore_activity_kind
    CHECK (kind IN ('COMPLETED', 'APPROVED', 'REJECTED', 'UNCOMPLETED', 'REVERSED', 'REDEEMED', 'DECLINED',
                    'ADJUSTED', 'GAMES', 'POINTS_REQUESTED', 'POINTS_APPROVED', 'POINTS_DECLINED', 'LEARN',
                    'FLASHCARDS'));
