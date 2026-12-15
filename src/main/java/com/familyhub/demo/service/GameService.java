package com.familyhub.demo.service;

import com.familyhub.demo.dto.ChoreAssigneeGroupResponse;
import com.familyhub.demo.dto.GameExtendRequest;
import com.familyhub.demo.dto.GameSessionRequest;
import com.familyhub.demo.dto.GameSessionResponse;
import com.familyhub.demo.dto.GameSettingsRequest;
import com.familyhub.demo.dto.GameSettingsResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.ChoreActivityKind;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.GameSession;
import com.familyhub.demo.model.GameSettings;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.ChoreActivityRepository;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.GameSessionRepository;
import com.familyhub.demo.repository.GameSettingsRepository;
import com.familyhub.demo.repository.RewardRedemptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Play time bought with chore points (plan PLAN-2026-11-29-games.md), 1 point per 2
 * minutes unless a parent sets another price. Parents play free, any number of minutes up
 * to an hour; every session is at most an hour and none runs with no end since 2026-12-14
 * (a forgotten one let anyone play as a parent), and time is added when it runs out
 * ({@link #extend}). Parents' sessions still get a 0-point GAMES line, so the log shows all play time. A session is one
 * transaction: the limits a parent switched on are checked for kids (never for parents),
 * then the points are spent as a GAMES line in the points log. Ending early refunds
 * nothing. A session's end is the server's {@code endsAt}, so no screen can stretch it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GameService {
    /** The longest any session (or added time) can be: an hour, for kids and parents (user, 2026-12-14). */
    static final int MAX_MINUTES = 60;
    /**
     * How long after its end a session can still get more time: the game waits paused on
     * the screen meanwhile. Past this, start a new session.
     */
    static final Duration EXTEND_GRACE = Duration.ofMinutes(5);
    private static final String PLAY_AT_MOST = "Play time is at most %d minutes at a time.".formatted(MAX_MINUTES);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US);

    private final GameSettingsRepository settingsRepository;
    private final GameSessionRepository sessionRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ChoreActivityRepository choreActivityRepository;
    private final RewardRedemptionRepository rewardRedemptionRepository;
    private final ChoreActivityLog choreActivityLog;
    private final ChoreService choreService;
    private final ParentPinService parentPinService;
    private final Clock clock;

    /** The family's settings, or the defaults when a parent never changed them. */
    public GameSettingsResponse settings(Family family) {
        return GameSettingsResponse.toDto(settingsOf(family));
    }

    /**
     * Changes the settings fields the request carries, after a parent's PIN.
     *
     * @throws AccessDeniedException for a kid, a wrong PIN or a locked PIN (403)
     * @throws BadRequestException   for allowed hours switched on without both times (400)
     */
    @Transactional
    public GameSettingsResponse updateSettings(Family family, GameSettingsRequest request) {
        parentPinService.verify(family, request.approverMemberId(), request.pin());
        GameSettings s = settingsOf(family);
        if (request.enabled() != null) s.setEnabled(request.enabled());
        if (request.pointsPerBlock() != null) s.setPointsPerBlock(request.pointsPerBlock());
        if (request.blockMinutes() != null) s.setBlockMinutes(request.blockMinutes());
        if (request.allowedHoursEnabled() != null) s.setAllowedHoursEnabled(request.allowedHoursEnabled());
        if (request.allowedFrom() != null) s.setAllowedFrom(request.allowedFrom());
        if (request.allowedUntil() != null) s.setAllowedUntil(request.allowedUntil());
        if (request.dailyCapEnabled() != null) s.setDailyCapEnabled(request.dailyCapEnabled());
        if (request.dailyCapMinutes() != null) s.setDailyCapMinutes(request.dailyCapMinutes());
        if (request.choresFirst() != null) s.setChoresFirst(request.choresFirst());
        if (request.pinToStart() != null) s.setPinToStart(request.pinToStart());
        if (request.maxPointsPerSession() != null) s.setMaxPointsPerSession(request.maxPointsPerSession());
        if (request.addTimeEnabled() != null) s.setAddTimeEnabled(request.addTimeEnabled());
        if (s.isAllowedHoursEnabled() && (s.getAllowedFrom() == null || s.getAllowedUntil() == null
                || s.getAllowedFrom().equals(s.getAllowedUntil()))) {
            throw new BadRequestException("Choose when games open and close.");
        }
        if (s.isDailyCapEnabled() && s.getDailyCapMinutes() == null) {
            throw new BadRequestException("Choose how many minutes a day.");
        }
        return GameSettingsResponse.toDto(settingsRepository.save(s));
    }

    /**
     * Sells a session: checks the family's limits for a kid, then spends the points.
     *
     * @throws ResourceNotFoundException for a member of another family (404)
     * @throws BadRequestException       for a length that isn't whole blocks (400)
     * @throws AccessDeniedException     when a parent's PIN is needed and missing or wrong (403): always
     *                                   the playing parent's own for a parent's game, and an approving
     *                                   parent's for a kid's when the family asks for one
     * @throws ConflictException         when games are off, a kid's session costs more than the most
     *                                   allowed, a limit says no, the member is already playing, or
     *                                   their free points don't cover it (409); a kids' limit (chores
     *                                   first, the daily cap, the hours) carries code KID_LIMIT, which
     *                                   {@code parentOverride} with a parent's PIN lifts
     */
    @Transactional
    public GameSessionResponse start(Family family, GameSessionRequest request) {
        GameSettings s = settingsOf(family);
        FamilyMember member = familyMemberRepository.findById(request.memberId())
                .filter(m -> m.getFamily().getId().equals(family.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.memberId()));
        if (!s.isEnabled()) {
            throw new ConflictException("Games are switched off.");
        }
        boolean kid = member.getRole() == MemberRole.KID;
        if (request.isUnlimited()) {
            throw new BadRequestException(PLAY_AT_MOST);
        }
        int minutes = request.minutes() == null ? 0 : request.minutes();
        if (minutes < 1) {
            throw new BadRequestException("Choose how long.");
        }
        if (minutes > MAX_MINUTES) {
            throw new BadRequestException(PLAY_AT_MOST);
        }
        // Kids buy whole blocks, at most MAX_MINUTES; parents play any length (user, 2026-12-01).
        if (kid && (minutes < s.getBlockMinutes() || minutes > MAX_MINUTES
                || minutes % s.getBlockMinutes() != 0)) {
            throw new BadRequestException("Play time comes in blocks of %d minutes, up to %d minutes."
                    .formatted(s.getBlockMinutes(), MAX_MINUTES));
        }
        Instant now = Instant.now(clock);
        if (sessionRepository.findActive(family, now).stream()
                .anyMatch(session -> session.getMember().getId().equals(member.getId()))) {
            throw new ConflictException(member.getName() + " is already playing.");
        }
        // Parents play free (user, 2026-11-29); kids pay by the block.
        int cost = kid ? minutes / s.getBlockMinutes() * s.getPointsPerBlock() : 0;
        if (kid) {
            if (cost > s.getMaxPointsPerSession()) {
                throw new ConflictException("%s can spend at most %d points on one session; %d minutes cost %d."
                        .formatted(member.getName(), s.getMaxPointsPerSession(), minutes, cost));
            }
            checkKidLimits(family, s, member, minutes, now, request);
        } else {
            // Parents play free, so their own PIN proves it is them and not a kid
            // tapping a parent's name for free time (user, 2026-12-09).
            if (request.pin() == null || request.pin().isBlank()) {
                throw new AccessDeniedException(member.getName() + "'s PIN is needed to play.");
            }
            parentPinService.verify(family, member.getId(), request.pin());
        }
        int free = cost == 0 ? 0
                : choreActivityRepository.sumPoints(member) - rewardRedemptionRepository.sumPendingPoints(member);
        if (cost > 0 && free < cost) {
            throw new ConflictException("%s has %d points free; %d minutes cost %d."
                    .formatted(member.getName(), Math.max(free, 0), minutes, cost));
        }

        GameSession session = new GameSession();
        session.setFamily(family);
        session.setMember(member);
        session.setMinutes(minutes);
        session.setPoints(cost);
        session.setGame(request.game() == null || request.game().isBlank() ? null : request.game().trim());
        session.setStartedAt(now);
        session.setEndsAt(now.plus(Duration.ofMinutes(minutes)));
        GameSession saved = sessionRepository.save(session);
        String label = "Games, " + minutes + " min";
        choreActivityLog.recordReward(family, label, member, ChoreActivityKind.GAMES,
                -cost, null, null);
        log.info("Game session started, familyId={}, memberId={}, minutes={}, points={}",
                family.getId(), member.getId(), minutes, cost);
        return GameSessionResponse.toDto(saved);
    }

    /**
     * Adds time to a session while it runs or up to {@link #EXTEND_GRACE} after its end,
     * while the game waits paused (user, 2026-12-14). A kid pays with their own points at
     * the usual price, in whole blocks, under the kids' limits but with no PIN; a parent's
     * PIN makes the time free and lifts those limits (any length, like a parent's own
     * game, which always needs that parent's PIN). Time added after the end runs from
     * now, so the paused wait isn't charged.
     *
     * @throws ResourceNotFoundException for a session of another family (404)
     * @throws BadRequestException       for more than an hour, or a kid's length that isn't whole blocks (400)
     * @throws AccessDeniedException     for a parent's game without that parent's PIN, or a wrong PIN (403)
     * @throws ConflictException         when adding time is switched off, the session was stopped or ended
     *                                   too long ago, or a kid's points or limits say no (409)
     */
    @Transactional
    public GameSessionResponse extend(Family family, UUID sessionId, GameExtendRequest request) {
        GameSession session = sessionRepository.findByIdAndFamily(sessionId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Game session", sessionId));
        GameSettings s = settingsOf(family);
        if (!s.isEnabled() || !s.isAddTimeEnabled()) {
            throw new ConflictException("Adding time is switched off.");
        }
        Instant now = Instant.now(clock);
        if (session.getEndedAt() != null || session.getEndsAt() == null
                || now.isAfter(session.getEndsAt().plus(EXTEND_GRACE))) {
            throw new ConflictException("Time's up: start a new game time.");
        }
        int minutes = request.minutes();
        if (minutes < 1 || minutes > MAX_MINUTES) {
            throw new BadRequestException(PLAY_AT_MOST);
        }
        FamilyMember member = session.getMember();
        boolean kid = member.getRole() == MemberRole.KID;
        int cost = 0;
        if (!kid && !(request.hasParentPin() && request.approverMemberId().equals(member.getId()))) {
            // A parent's own game: their own PIN, as when they started it.
            throw new AccessDeniedException(member.getName() + "'s PIN is needed to add time.");
        }
        if (request.hasParentPin()) {
            parentPinService.verify(family, request.approverMemberId(), request.pin());
        } else {
            if (minutes < s.getBlockMinutes() || minutes % s.getBlockMinutes() != 0) {
                throw new BadRequestException("Play time comes in blocks of %d minutes, up to %d minutes."
                        .formatted(s.getBlockMinutes(), MAX_MINUTES));
            }
            cost = minutes / s.getBlockMinutes() * s.getPointsPerBlock();
            if (cost > s.getMaxPointsPerSession()) {
                throw new ConflictException("%s can spend at most %d points at a time; %d minutes cost %d."
                        .formatted(member.getName(), s.getMaxPointsPerSession(), minutes, cost));
            }
            checkKidRules(family, s, member, minutes, now);
            int free = choreActivityRepository.sumPoints(member) - rewardRedemptionRepository.sumPendingPoints(member);
            if (free < cost) {
                throw new ConflictException("%s has %d points free; %d minutes cost %d."
                        .formatted(member.getName(), Math.max(free, 0), minutes, cost));
            }
        }
        Instant from = now.isAfter(session.getEndsAt()) ? now : session.getEndsAt();
        session.setEndsAt(from.plus(Duration.ofMinutes(minutes)));
        session.setMinutes(session.getMinutes() + minutes);
        session.setPoints(session.getPoints() + cost);
        GameSession saved = sessionRepository.save(session);
        choreActivityLog.recordReward(family, "Games, " + minutes + " more min", member, ChoreActivityKind.GAMES,
                -cost, null, null);
        log.info("Game time added, familyId={}, memberId={}, minutes={}, points={}, byParent={}",
                family.getId(), member.getId(), minutes, cost, request.hasParentPin());
        return GameSessionResponse.toDto(saved);
    }

    /** Sessions running now, for every screen's countdown. */
    public List<GameSessionResponse> active(Family family) {
        return sessionRepository.findActive(family, Instant.now(clock)).stream()
                .map(GameSessionResponse::toDto)
                .toList();
    }

    /**
     * Ends a session early; nothing is refunded.
     *
     * @throws ResourceNotFoundException for a session of another family (404)
     */
    @Transactional
    public void end(Family family, UUID sessionId) {
        end(family, sessionId, null, null);
    }

    @Transactional
    public void end(Family family, UUID sessionId, UUID requesterMemberId, String parentPass) {
        GameSession session = sessionRepository.findByIdAndFamily(sessionId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Game session", sessionId));
        boolean isOwnSession = requesterMemberId != null
                && session.getMember() != null
                && requesterMemberId.equals(session.getMember().getId());
        if (!isOwnSession) {
            parentPinService.requireParentPassIfConfigured(family, parentPass);
        }
        Instant now = Instant.now(clock);
        if (session.isActive(now)) {
            session.setEndedAt(now);
            sessionRepository.save(session);
        }
    }

    // ---------------------------------------------------------------- limits

    private void checkKidLimits(Family family, GameSettings s, FamilyMember member, int minutes, Instant now,
                                GameSessionRequest request) {
        if (request.isParentOverride()) {
            // "Play anyway" (user, 2026-12-10): a parent's PIN lifts chores first, the daily
            // cap and the hours. It also counts as the OK pinToStart asks for. Points are
            // checked by the caller as usual.
            if (request.approverMemberId() == null || request.pin() == null || request.pin().isBlank()) {
                throw new AccessDeniedException("A parent's PIN is needed to play anyway.");
            }
            parentPinService.verify(family, request.approverMemberId(), request.pin());
            log.info("Kids' game limits lifted by a parent, familyId={}, memberId={}, approverId={}",
                    family.getId(), member.getId(), request.approverMemberId());
            return;
        }
        checkKidRules(family, s, member, minutes, now);
        if (s.isPinToStart()) {
            if (request.approverMemberId() == null || request.pin() == null || request.pin().isBlank()) {
                throw new AccessDeniedException("A parent's PIN is needed to start games.");
            }
            parentPinService.verify(family, request.approverMemberId(), request.pin());
        }
    }

    /** The kids' limits a parent switched on: the allowed hours, the daily cap and chores first. */
    private void checkKidRules(Family family, GameSettings s, FamilyMember member, int minutes, Instant now) {
        ZoneId zone = ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
        ZonedDateTime local = now.atZone(zone);
        if (s.isAllowedHoursEnabled()) {
            checkAllowedHours(s.getAllowedFrom(), s.getAllowedUntil(), local.toLocalTime(), minutes);
        }
        if (s.isDailyCapEnabled() && s.getDailyCapMinutes() != null) {
            Instant dayStart = local.toLocalDate().atStartOfDay(zone).toInstant();
            int used = sessionRepository.sumMinutesSince(member, dayStart);
            int left = s.getDailyCapMinutes() - used;
            if (minutes > left) {
                throw new ConflictException(left <= 0
                        ? member.getName() + " has used today's game time."
                        : "%s has %d more minutes of games today.".formatted(member.getName(), left),
                        ConflictException.KID_LIMIT);
            }
        }
        if (s.isChoresFirst() && choresLeftToday(family, member) > 0) {
            throw new ConflictException(member.getName() + " has chores to finish first.",
                    ConflictException.KID_LIMIT);
        }
    }

    /**
     * The session must start inside the window and end by its close. A window whose
     * close is earlier than its open runs past midnight (say 20:00 to 01:00).
     */
    private static void checkAllowedHours(LocalTime from, LocalTime until, LocalTime now, int minutes) {
        boolean overnight = until.isBefore(from);
        boolean open = overnight
                ? !now.isBefore(from) || now.isBefore(until)
                : !now.isBefore(from) && now.isBefore(until);
        if (!open) {
            throw new ConflictException("Games open at " + CLOCK.format(from) + ".", ConflictException.KID_LIMIT);
        }
        long left = Duration.between(now, until).toMinutes();
        if (left < 0) {
            left += 24 * 60;
        }
        if (minutes > left) {
            throw new ConflictException("Games close at %s; there's time for %d minutes."
                    .formatted(CLOCK.format(until), left), ConflictException.KID_LIMIT);
        }
    }

    /** The member's own chores for today not yet ticked (a tick waiting for a parent counts as done). */
    private int choresLeftToday(Family family, FamilyMember member) {
        return choreService.getBoard(family).today().assignees().stream()
                .filter(group -> group.member() != null && group.member().id().equals(member.getId()))
                .mapToInt(group -> group.summary().remaining())
                .sum();
    }

    private GameSettings settingsOf(Family family) {
        return settingsRepository.findById(family.getId()).orElseGet(() -> {
            GameSettings defaults = new GameSettings();
            defaults.setFamilyId(family.getId());
            return defaults;
        });
    }
}
