package com.familyhub.demo.service;

import com.familyhub.demo.dto.GameScoreRequest;
import com.familyhub.demo.dto.GameScoreResponse;
import com.familyhub.demo.dto.GameScoreResult;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.GameBestScore;
import com.familyhub.demo.model.GameSession;
import com.familyhub.demo.repository.GameBestScoreRepository;
import com.familyhub.demo.repository.GameSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The family leaderboard (plan PLAN-2026-12-01-touch-games.md): each member's best score
 * per game. A score belongs to the member whose session it is sent with, so a screen can't
 * put it under someone else's name. Only the games that keep a score are accepted.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GameScoreService {
    /** The app's games that keep a score; the others have nothing to rank. */
    static final Set<String> SCORED_GAMES = Set.of("fruit-chop", "mole-bop", "brick-breaker", "bubble-pop",
            "slide-merge", "pupduku", "tag-team-dash", "treasure-drop",
            // The co-op hero games (web 2026-12-14): one team score, kept under the session's member.
            "castle-keep", "rainbow-bridge", "pancake-rush", "garden-grow");
    /**
     * How long after a session ends its score still counts: the app sends the last round's
     * score as the game closes, which can be just after the time runs out.
     */
    static final Duration GRACE = Duration.ofMinutes(2);

    private final GameSessionRepository sessionRepository;
    private final GameBestScoreRepository scoreRepository;
    private final Clock clock;

    /**
     * Keeps a round's score if it beats the player's best.
     *
     * @throws BadRequestException       for a game that keeps no score (400)
     * @throws ResourceNotFoundException for a session of another family (404)
     * @throws ConflictException         when the session ended more than two minutes ago (409)
     */
    @Transactional
    public GameScoreResult record(Family family, UUID sessionId, GameScoreRequest request) {
        if (!SCORED_GAMES.contains(request.game())) {
            throw new BadRequestException("That game keeps no score.");
        }
        GameSession session = sessionRepository.findByIdAndFamily(sessionId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Game session", sessionId));
        Instant now = Instant.now(clock);
        Instant over = overAt(session);
        if (over != null && now.isAfter(over.plus(GRACE))) {
            throw new ConflictException("That game time is over, so the score can't be saved.");
        }

        FamilyMember member = session.getMember();
        int score = request.score();
        GameBestScore best = scoreRepository.findByMemberAndGame(member, request.game()).orElse(null);
        boolean newBest = best == null || score > best.getScore();
        if (newBest) {
            if (best == null) {
                best = new GameBestScore();
                best.setFamily(family);
                best.setMember(member);
                best.setGame(request.game());
            }
            best.setScore(score);
            best.setAchievedAt(now);
            best = scoreRepository.save(best);
        }
        Integer others = scoreRepository.findBestOfOthers(family, request.game(), member);
        boolean familyRecord = newBest && (others == null || best.getScore() > others);
        return new GameScoreResult(request.game(), score, best.getScore(), newBest, familyRecord);
    }

/** When a session stopped: when someone stopped it, or its end time; null while one with no limit runs. */
    private static Instant overAt(GameSession session) {
        Instant stopped = session.getEndedAt();
        Instant ends = session.getEndsAt();
        if (stopped == null) return ends;
        return ends == null || stopped.isBefore(ends) ? stopped : ends;
    }

    /** The family's board: every member's best in each game, best first within a game. */
    public List<GameScoreResponse> board(Family family) {
        return scoreRepository.findByFamilyOrderByGameAscScoreDescAchievedAtAsc(family).stream()
                .map(GameScoreResponse::toDto)
                .toList();
    }
}
