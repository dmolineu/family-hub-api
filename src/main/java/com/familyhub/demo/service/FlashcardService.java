package com.familyhub.demo.service;

import com.familyhub.demo.dto.FlashcardDtos.CardRequest;
import com.familyhub.demo.dto.FlashcardDtos.CardResponse;
import com.familyhub.demo.dto.FlashcardDtos.DeckCreateRequest;
import com.familyhub.demo.dto.FlashcardDtos.DeckResponse;
import com.familyhub.demo.dto.FlashcardDtos.DeckUpdateRequest;
import com.familyhub.demo.dto.FlashcardDtos.ReviewRequest;
import com.familyhub.demo.dto.FlashcardDtos.ReviewResponse;
import com.familyhub.demo.dto.FlashcardDtos.StarterResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.ChoreActivityKind;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.Flashcard;
import com.familyhub.demo.model.FlashcardDeck;
import com.familyhub.demo.model.FlashcardProgress;
import com.familyhub.demo.model.FlashcardReview;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.FlashcardAwardRepository;
import com.familyhub.demo.repository.FlashcardDeckRepository;
import com.familyhub.demo.repository.FlashcardProgressRepository;
import com.familyhub.demo.repository.FlashcardRepository;
import com.familyhub.demo.repository.FlashcardReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Flashcards inside Learn (homelab plan PLAN-2026-12-13-phase5.md, step 2). Anyone may
 * practise; only a parent (the unlock, once a parent has a PIN) may change decks.
 *
 * <p>The day's practice for a member and deck is: cards due now, cards answered Again
 * in the last minutes (they come back shortly), and up to {@value #NEW_PER_DAY} new
 * cards. Emptying it, with at least {@value #MIN_REVIEWS} answers that day (or every card
 * of a smaller deck), earns the deck's points once a day (user, 2026-12-13).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FlashcardService {

    static final int NEW_PER_DAY = 10;
    static final int MIN_REVIEWS = 10;
    private static final int QUEUE_SIZE = 20;
    /** Cards answered Again are due a minute later; this window keeps them in today's queue. */
    private static final Duration RELEARN_WINDOW = Duration.ofMinutes(10);

    private final FlashcardDeckRepository deckRepository;
    private final FlashcardRepository cardRepository;
    private final FlashcardProgressRepository progressRepository;
    private final FlashcardReviewRepository reviewRepository;
    private final FlashcardAwardRepository awardRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ParentPinService parentPinService;
    private final ChoreActivityLog choreActivityLog;
    private final FsrsScheduler scheduler;
    private final Clock clock;

    /** @return the starter decks on offer */
    public List<StarterResponse> starters() {
        return FlashcardStarterDecks.all().stream()
                .map(s -> new StarterResponse(s.key(), s.title(), s.subject(), s.cards().size()))
                .toList();
    }

    /**
     * The family's decks. With a member, only the decks they practise, with their counts.
     *
     * @throws ResourceNotFoundException for a member of another family (404)
     */
    public List<DeckResponse> decks(Family family, UUID memberId) {
        if (memberId != null) {
            member(family, memberId);
        }
        Instant now = Instant.now(clock);
        Instant dayStart = dayStart(family, now);
        return deckRepository.findByFamilyOrderByCreatedAtAsc(family).stream()
                .filter(d -> memberId == null || d.isFor(memberId))
                .map(d -> toResponse(family, d, memberId, now, dayStart))
                .toList();
    }

    /**
     * Adds a starter deck (parent unlock).
     *
     * @throws BadRequestException for an unknown starter (400)
     */
    @Transactional
    public DeckResponse addStarter(Family family, String key, UUID memberId, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        FlashcardStarterDecks.Starter starter = FlashcardStarterDecks.find(key)
                .orElseThrow(() -> new BadRequestException("No starter deck called " + key + "."));
        List<CardRequest> cards = starter.cards().stream().map(c -> new CardRequest(c.front(), c.back())).toList();
        FlashcardDeck deck = newDeck(family, starter.title(), starter.subject(), memberId, null);
        deck.setStarterKey(starter.key());
        return saveWithCards(family, deck, cards);
    }

    /** Makes a deck with its first cards (parent unlock). */
    @Transactional
    public DeckResponse create(Family family, DeckCreateRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        FlashcardDeck deck = newDeck(family, request.title(), request.subject(), request.memberId(),
                request.pointsPerSession());
        return saveWithCards(family, deck, request.cards() == null ? List.of() : request.cards());
    }

    /** Changes a deck's details; its cards and everyone's progress stay (parent unlock). */
    @Transactional
    public DeckResponse update(Family family, UUID deckId, DeckUpdateRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        FlashcardDeck deck = deck(family, deckId);
        if (request.memberId() != null) {
            member(family, request.memberId());
        }
        deck.setTitle(request.title().trim());
        deck.setSubject(blankToNull(request.subject()));
        deck.setMemberId(request.memberId());
        if (request.pointsPerSession() != null) {
            deck.setPointsPerSession(request.pointsPerSession());
        }
        deckRepository.save(deck);
        return toResponse(family, deck, null, Instant.now(clock), dayStart(family, Instant.now(clock)));
    }

    /** Removes a deck with its cards and progress (parent unlock). */
    @Transactional
    public void delete(Family family, UUID deckId, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        deckRepository.delete(deck(family, deckId));
        log.info("Flashcard deck removed, familyId={}, deckId={}", family.getId(), deckId);
    }

    /** @return a deck's cards, in order */
    public List<CardResponse> cards(Family family, UUID deckId) {
        deck(family, deckId);
        return cardRepository.findByDeckIdOrderBySortOrderAsc(deckId).stream().map(FlashcardService::toCard).toList();
    }

    /** Adds a card at the end of a deck (parent unlock). */
    @Transactional
    public CardResponse addCard(Family family, UUID deckId, CardRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        deck(family, deckId);
        return toCard(cardRepository.save(newCard(deckId, request, cardRepository.nextSortOrder(deckId))));
    }

    /** Changes a card's sides; everyone's progress on it stays (parent unlock). */
    @Transactional
    public CardResponse updateCard(Family family, UUID cardId, CardRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        Flashcard card = card(family, cardId);
        card.setFront(request.front().trim());
        card.setBack(request.back().trim());
        return toCard(cardRepository.save(card));
    }

    /** Removes a card (parent unlock). */
    @Transactional
    public void deleteCard(Family family, UUID cardId, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        cardRepository.delete(card(family, cardId));
    }

    /**
     * The member's practice for this deck now: due cards first, then new ones.
     *
     * @throws ResourceNotFoundException for a deck or member of another family, or a deck not theirs (404)
     */
    public List<CardResponse> queue(Family family, UUID deckId, UUID memberId) {
        FlashcardDeck deck = practisable(family, deckId, memberId);
        Instant now = Instant.now(clock);
        return queueCards(family, deck, memberId, now, dayStart(family, now)).stream()
                .limit(QUEUE_SIZE).map(FlashcardService::toCard).toList();
    }

    /**
     * Records an answer, schedules the card and, when it empties the day's practice,
     * awards the deck's points once for the day.
     *
     * @throws BadRequestException       for a rating other than AGAIN, HARD, GOOD or EASY (400)
     * @throws ResourceNotFoundException for a card or member of another family (404)
     */
    @Transactional
    public ReviewResponse review(Family family, UUID cardId, ReviewRequest request) {
        FsrsScheduler.Rating rating = parseRating(request.rating());
        if (request.memberId() == null) {
            throw new BadRequestException("Who is practising? memberId is required.");
        }
        Flashcard card = card(family, cardId);
        FlashcardDeck deck = practisable(family, card.getDeckId(), request.memberId());
        FamilyMember member = member(family, request.memberId());
        Instant now = Instant.now(clock);
        Instant dayStart = dayStart(family, now);

        FlashcardProgress progress = progressRepository.findByCardIdAndMemberId(cardId, member.getId())
                .orElse(null);
        FsrsScheduler.State previous = progress == null ? null : new FsrsScheduler.State(
                progress.getStability(), progress.getDifficulty(), progress.getReps(), progress.getLapses());
        double elapsedDays = progress == null ? 0
                : Duration.between(progress.getLastReviewedAt(), now).toMinutes() / 1440.0;
        FsrsScheduler.Outcome outcome = scheduler.review(previous, rating, elapsedDays);
        if (progress == null) {
            progress = new FlashcardProgress();
            progress.setCardId(cardId);
            progress.setDeckId(deck.getId());
            progress.setMemberId(member.getId());
            progress.setFirstReviewedAt(now);
        }
        progress.setStability(outcome.state().stability());
        progress.setDifficulty(outcome.state().difficulty());
        progress.setReps(outcome.state().reps());
        progress.setLapses(outcome.state().lapses());
        progress.setDueAt(now.plus(outcome.interval()));
        progress.setLastReviewedAt(now);
        progressRepository.save(progress);

        FlashcardReview review = new FlashcardReview();
        review.setFamilyId(family.getId());
        review.setMemberId(member.getId());
        review.setDeckId(deck.getId());
        review.setCardId(cardId);
        review.setRating(rating.name());
        review.setElapsedMs(request.elapsedMs() == null ? 0 : request.elapsedMs());
        review.setReviewedAt(now);
        reviewRepository.save(review);

        int queueLeft = queueCards(family, deck, member.getId(), now, dayStart).size();
        int reviewedToday = (int) reviewRepository.countByMemberIdAndDeckIdAndReviewedAtGreaterThanEqual(
                member.getId(), deck.getId(), dayStart);
        int awarded = 0;
        int needed = (int) Math.min(MIN_REVIEWS, cardRepository.countByDeckId(deck.getId()));
        if (queueLeft == 0 && reviewedToday >= needed && deck.getPointsPerSession() > 0
                && awardRepository.insertIfAbsent(member.getId(), deck.getId(), localDay(family, now),
                deck.getPointsPerSession(), now) == 1) {
            awarded = deck.getPointsPerSession();
            choreActivityLog.recordReward(family, "Flashcards: " + deck.getTitle(), member,
                    ChoreActivityKind.FLASHCARDS, awarded, null, null);
            log.info("Flashcard points, familyId={}, memberId={}, deckId={}, points={}",
                    family.getId(), member.getId(), deck.getId(), awarded);
        }
        return new ReviewResponse(progress.getDueAt(), queueLeft, reviewedToday, awarded);
    }

    /**
     * Minutes on flashcards since a moment, each answer counting at most a minute, for
     * the member's Learn time.
     */
    public int minutesSince(UUID memberId, Instant since) {
        long ms = reviewRepository.sumCappedElapsedMs(memberId, since);
        return (int) Math.ceil(ms / 60_000.0);
    }

    // ------------------------------------------------------------ internals

    private List<Flashcard> queueCards(Family family, FlashcardDeck deck, UUID memberId, Instant now,
                                       Instant dayStart) {
        List<Flashcard> queue = new ArrayList<>();
        List<FlashcardProgress> due = progressRepository
                .findByMemberIdAndDeckIdAndDueAtLessThanEqualOrderByDueAtAsc(memberId, deck.getId(),
                        now.plus(RELEARN_WINDOW));
        for (FlashcardProgress p : due) {
            cardRepository.findById(p.getCardId()).ifPresent(queue::add);
        }
        int newLeft = newLeft(deck.getId(), memberId, dayStart);
        if (newLeft > 0) {
            queue.addAll(cardRepository.findUnseen(deck.getId(), memberId).stream().limit(newLeft).toList());
        }
        return queue;
    }

    private int newLeft(UUID deckId, UUID memberId, Instant dayStart) {
        long introduced = progressRepository.countByMemberIdAndDeckIdAndFirstReviewedAtGreaterThanEqual(
                memberId, deckId, dayStart);
        return (int) Math.max(0, NEW_PER_DAY - introduced);
    }

    private DeckResponse toResponse(Family family, FlashcardDeck d, UUID memberId, Instant now, Instant dayStart) {
        int cardCount = (int) cardRepository.countByDeckId(d.getId());
        if (memberId == null) {
            return new DeckResponse(d.getId(), d.getTitle(), d.getSubject(), d.getMemberId(),
                    d.getPointsPerSession(), d.getStarterKey(), cardCount, 0, 0, 0, false);
        }
        int due = progressRepository.findByMemberIdAndDeckIdAndDueAtLessThanEqualOrderByDueAtAsc(
                memberId, d.getId(), now.plus(RELEARN_WINDOW)).size();
        int unseen = cardRepository.findUnseen(d.getId(), memberId).size();
        int fresh = Math.min(unseen, newLeft(d.getId(), memberId, dayStart));
        int reviewed = (int) reviewRepository.countByMemberIdAndDeckIdAndReviewedAtGreaterThanEqual(
                memberId, d.getId(), dayStart);
        boolean awarded = awardRepository.existsFor(memberId, d.getId(), localDay(family, now));
        return new DeckResponse(d.getId(), d.getTitle(), d.getSubject(), d.getMemberId(), d.getPointsPerSession(),
                d.getStarterKey(), cardCount, due, fresh, reviewed, awarded);
    }

    private DeckResponse saveWithCards(Family family, FlashcardDeck deck, List<CardRequest> cards) {
        FlashcardDeck saved = deckRepository.save(deck);
        List<Flashcard> toSave = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            toSave.add(newCard(saved.getId(), cards.get(i), i));
        }
        cardRepository.saveAll(toSave);
        log.info("Flashcard deck added, familyId={}, deckId={}, cards={}", family.getId(), saved.getId(), cards.size());
        Instant now = Instant.now(clock);
        return toResponse(family, saved, null, now, dayStart(family, now));
    }

    private FlashcardDeck newDeck(Family family, String title, String subject, UUID memberId, Integer points) {
        if (memberId != null) {
            member(family, memberId);
        }
        FlashcardDeck deck = new FlashcardDeck();
        deck.setFamily(family);
        deck.setTitle(title.trim());
        deck.setSubject(blankToNull(subject));
        deck.setMemberId(memberId);
        if (points != null) {
            deck.setPointsPerSession(points);
        }
        deck.setCreatedAt(Instant.now(clock));
        return deck;
    }

    private Flashcard newCard(UUID deckId, CardRequest request, int sortOrder) {
        Flashcard card = new Flashcard();
        card.setDeckId(deckId);
        card.setFront(request.front().trim());
        card.setBack(request.back().trim());
        card.setSortOrder(sortOrder);
        card.setCreatedAt(Instant.now(clock));
        return card;
    }

    private FlashcardDeck deck(Family family, UUID deckId) {
        return deckRepository.findByIdAndFamily(deckId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Flashcard deck", deckId));
    }

    /** A deck the member practises: shared, or their own. */
    private FlashcardDeck practisable(Family family, UUID deckId, UUID memberId) {
        FlashcardDeck deck = deck(family, deckId);
        member(family, memberId);
        if (!deck.isFor(memberId)) {
            throw new ResourceNotFoundException("Flashcard deck", deckId);
        }
        return deck;
    }

    private Flashcard card(Family family, UUID cardId) {
        Flashcard card = cardRepository.findById(cardId)
                .orElseThrow(() -> new ResourceNotFoundException("Flashcard", cardId));
        deckRepository.findByIdAndFamily(card.getDeckId(), family)
                .orElseThrow(() -> new ResourceNotFoundException("Flashcard", cardId));
        return card;
    }

    private FamilyMember member(Family family, UUID memberId) {
        return familyMemberRepository.findByFamily(family).stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Family member", memberId));
    }

    private static FsrsScheduler.Rating parseRating(String rating) {
        try {
            return FsrsScheduler.Rating.valueOf(rating.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException("Rating must be AGAIN, HARD, GOOD or EASY.");
        }
    }

    private static CardResponse toCard(Flashcard c) {
        return new CardResponse(c.getId(), c.getFront(), c.getBack());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ZoneId zone(Family family) {
        return ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
    }

    private static Instant dayStart(Family family, Instant now) {
        return localDay(family, now).atStartOfDay(zone(family)).toInstant();
    }

    private static LocalDate localDay(Family family, Instant now) {
        return now.atZone(zone(family)).toLocalDate();
    }
}
