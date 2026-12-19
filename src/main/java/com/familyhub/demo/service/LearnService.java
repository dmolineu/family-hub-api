package com.familyhub.demo.service;

import com.familyhub.demo.dto.LearnMemberLimitDto;
import com.familyhub.demo.dto.LearnSessionRequest;
import com.familyhub.demo.dto.LearnSessionResponse;
import com.familyhub.demo.dto.LearnSettingsRequest;
import com.familyhub.demo.dto.LearnSettingsResponse;
import com.familyhub.demo.dto.LearnTodayResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.ChoreActivityKind;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.LearnMemberLimit;
import com.familyhub.demo.model.LearnSession;
import com.familyhub.demo.model.LearnSettings;
import com.familyhub.demo.model.LearnSite;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.ChoreActivityRepository;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.LearnMemberLimitRepository;
import com.familyhub.demo.repository.LearnSessionRepository;
import com.familyhub.demo.repository.LearnSettingsRepository;
import com.familyhub.demo.repository.LearnSiteRepository;
import com.familyhub.demo.repository.RewardRedemptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Learn's settings and sessions (plan PLAN-2026-12-13-learn-sites.md). Learn is free by
 * default; a parent may make it cost points at Learn's own rate, apart from the games
 * price (user, 2026-12-13). Kids have a daily limit, 30 minutes unless a parent changes it
 * for the family or for one kid, counted apart from game time. Parents are never limited
 * and never pay, but their own PIN proves it is them. A session's end is the server's
 * {@code endsAt}, so no screen can stretch it. Stopping early refunds no points, but only
 * the minutes used (rounded up) count toward the day (phase 2: a kid who comes back from
 * the wall's Learn window after 2 minutes keeps the rest of their time).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LearnService {

    /** The longest session a kid can start at once. */
    static final int MAX_MINUTES = 180;

    private final LearnSettingsRepository settingsRepository;
    private final LearnMemberLimitRepository limitRepository;
    private final LearnSessionRepository sessionRepository;
    private final LearnSiteService siteService;
    private final LearnSiteRepository siteRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ChoreActivityRepository choreActivityRepository;
    private final RewardRedemptionRepository rewardRedemptionRepository;
    private final ChoreActivityLog choreActivityLog;
    private final ParentPinService parentPinService;
    private final FlashcardService flashcardService;
    private final Clock clock;

    /** The family's settings, or the defaults when a parent never changed them. */
    public LearnSettingsResponse settings(Family family) {
        return LearnSettingsResponse.toDto(settingsOf(family), limitRepository.findByFamilyIdOrderByMemberId(family.getId()));
    }

    /**
     * Changes the fields the request carries, after a parent's unlock.
     *
     * @throws AccessDeniedException     without a parent's unlock (403)
     * @throws ResourceNotFoundException for a limit on a member of another family (404)
     */
    @Transactional
    public LearnSettingsResponse updateSettings(Family family, LearnSettingsRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        LearnSettings s = settingsOf(family);
        if (request.enabled() != null) s.setEnabled(request.enabled());
        if (request.costsPoints() != null) s.setCostsPoints(request.costsPoints());
        if (request.pointsPerBlock() != null) s.setPointsPerBlock(request.pointsPerBlock());
        if (request.blockMinutes() != null) s.setBlockMinutes(request.blockMinutes());
        if (request.dailyCapEnabled() != null) s.setDailyCapEnabled(request.dailyCapEnabled());
        if (request.dailyCapMinutes() != null) s.setDailyCapMinutes(request.dailyCapMinutes());
        settingsRepository.save(s);
        if (request.memberLimits() != null) {
            replaceLimits(family, request.memberLimits());
        }
        return settings(family);
    }

    /**
     * Starts time on a site.
     *
     * @throws ResourceNotFoundException for a member or site of another family (404)
     * @throws BadRequestException       for a length out of range, or not whole blocks when Learn costs points (400)
     * @throws AccessDeniedException     for a parent's session without that parent's PIN (403)
     * @throws ConflictException         when Learn or the site is off, the site isn't for this member, they are
     *                                   already on one, the daily limit says no, or their free points don't cover
     *                                   it (409); the daily limit carries code KID_LIMIT
     */
    @Transactional
    public LearnSessionResponse start(Family family, LearnSessionRequest request) {
        LearnSettings s = settingsOf(family);
        FamilyMember member = familyMemberRepository.findById(request.memberId())
                .filter(m -> m.getFamily().getId().equals(family.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.memberId()));
        LearnSite site = siteService.find(family, request.siteId());
        if (!s.isEnabled()) {
            throw new ConflictException("Learn is switched off.");
        }
        if (!site.isEnabled() || !site.isFor(member.getId())) {
            throw new ConflictException(site.getTitle() + " isn't on " + member.getName() + "'s Learn list.");
        }
        boolean kid = member.getRole() == MemberRole.KID;
        int minutes = request.minutes();
        if (minutes < 1 || (kid && minutes > MAX_MINUTES)) {
            throw new BadRequestException("Choose 1 to %d minutes.".formatted(MAX_MINUTES));
        }
        boolean paid = kid && s.isCostsPoints();
        if (paid && minutes % s.getBlockMinutes() != 0) {
            throw new BadRequestException("Learn time comes in blocks of %d minutes, up to %d minutes."
                    .formatted(s.getBlockMinutes(), MAX_MINUTES));
        }
        Instant now = Instant.now(clock);
        if (sessionRepository.findActive(family, now).stream()
                .anyMatch(session -> session.getMember().getId().equals(member.getId()))) {
            throw new ConflictException(member.getName() + " is already on a Learn site.");
        }
        if (kid) {
            if (request.isParentOverride()) {
                if (request.approverMemberId() == null || request.pin() == null || request.pin().isBlank()) {
                    throw new AccessDeniedException("A parent's PIN is needed for extra Learn time.");
                }
                parentPinService.verify(family, request.approverMemberId(), request.pin());
                log.info("Kids' Learn daily limit lifted by a parent, familyId={}, memberId={}, approverId={}",
                        family.getId(), member.getId(), request.approverMemberId());
            } else {
                checkDailyLimit(family, s, member, minutes, now);
            }
        } else {
            // Parents are free and unlimited, so their own PIN proves it is them and not
            // a kid tapping a parent's name to skip the limit (as in games).
            if (request.pin() == null || request.pin().isBlank()) {
                throw new AccessDeniedException(member.getName() + "'s PIN is needed.");
            }
            parentPinService.verify(family, member.getId(), request.pin());
        }
        int cost = paid ? minutes / s.getBlockMinutes() * s.getPointsPerBlock() : 0;
        if (cost > 0) {
            int free = choreActivityRepository.sumPoints(member) - rewardRedemptionRepository.sumPendingPoints(member);
            if (free < cost) {
                throw new ConflictException("%s has %d points free; %d minutes cost %d."
                        .formatted(member.getName(), Math.max(free, 0), minutes, cost));
            }
        }

        LearnSession session = new LearnSession();
        session.setFamily(family);
        session.setMember(member);
        session.setSiteId(site.getId());
        session.setSiteTitle(site.getTitle());
        session.setMinutes(minutes);
        session.setPoints(cost);
        session.setStartedAt(now);
        session.setEndsAt(now.plus(Duration.ofMinutes(minutes)));
        LearnSession saved = sessionRepository.save(session);
        // Free Learn writes nothing to the points log; it would only fill it with zeros.
        if (cost > 0) {
            choreActivityLog.recordReward(family, "Learn: %s, %d min".formatted(site.getTitle(), minutes), member,
                    ChoreActivityKind.LEARN, -cost, null, null);
        }
        log.info("Learn session started, familyId={}, memberId={}, siteId={}, minutes={}, points={}",
                family.getId(), member.getId(), site.getId(), minutes, cost);
        return LearnSessionResponse.toDto(saved, site.getUrl());
    }

    /** Sessions running now, with their sites' addresses for the wall's helper. */
    public List<LearnSessionResponse> active(Family family) {
        Map<UUID, String> urls = siteRepository.findByFamilyOrderBySortOrderAscCreatedAtAsc(family).stream()
                .collect(Collectors.toMap(LearnSite::getId, LearnSite::getUrl));
        return sessionRepository.findActive(family, Instant.now(clock)).stream()
                .map(s -> LearnSessionResponse.toDto(s, s.getSiteId() == null ? null : urls.get(s.getSiteId())))
                .toList();
    }

    /** Each member's Learn minutes today and their limit (null for none), for the Learn screen. */
    public List<LearnTodayResponse> today(Family family) {
        LearnSettings s = settingsOf(family);
        Instant now = Instant.now(clock);
        Instant dayStart = dayStart(family, now);
        Map<UUID, Integer> own = limitRepository.findByFamilyIdOrderByMemberId(family.getId()).stream()
                .collect(Collectors.toMap(LearnMemberLimit::getMemberId, LearnMemberLimit::getDailyMinutes));
        return familyMemberRepository.findByFamily(family).stream()
                .map(m -> new LearnTodayResponse(m.getId(), m.getName(), usedMinutes(m, dayStart, now),
                        m.getRole() != MemberRole.KID || !s.isDailyCapEnabled() ? null
                                : own.getOrDefault(m.getId(), s.getDailyCapMinutes())))
                .toList();
    }

    /**
     * Stops a session early; nothing is refunded. The member it belongs to may stop it;
     * anyone else needs a parent's unlock.
     *
     * @throws ResourceNotFoundException for a session of another family (404)
     * @throws AccessDeniedException     for someone else's session without a parent's unlock (403)
     */
    @Transactional
    public void end(Family family, UUID sessionId, UUID requesterMemberId, String parentPass) {
        LearnSession session = sessionRepository.findByIdAndFamily(sessionId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Learn session", sessionId));
        if (requesterMemberId == null || !requesterMemberId.equals(session.getMember().getId())) {
            parentPinService.requireParentPassIfConfigured(family, parentPass);
        }
        Instant now = Instant.now(clock);
        if (session.isActive(now)) {
            session.setEndedAt(now);
            sessionRepository.save(session);
        }
    }

    // ---------------------------------------------------------------- limits

    private void checkDailyLimit(Family family, LearnSettings s, FamilyMember member, int minutes, Instant now) {
        if (!s.isDailyCapEnabled()) {
            return;
        }
        int limit = limitRepository.findById(member.getId())
                .map(LearnMemberLimit::getDailyMinutes)
                .orElse(s.getDailyCapMinutes());
        int left = limit - usedMinutes(member, dayStart(family, now), now);
        if (minutes > left) {
            throw new ConflictException(left <= 0
                    ? member.getName() + " has used today's Learn time."
                    : "%s has %d more minutes of Learn today.".formatted(member.getName(), left),
                    ConflictException.KID_LIMIT);
        }
    }

    private static Instant dayStart(Family family, Instant now) {
        ZoneId zone = ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
        return now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
    }

    /**
     * Minutes used since the day began: a session stopped early counts the minutes it ran,
     * rounded up (never more than it was started for); one still running or run to its end
     * counts all of its minutes. Flashcard time counts too (user, 2026-12-13), each answer
     * at most a minute.
     */
    private int usedMinutes(FamilyMember member, Instant dayStart, Instant now) {
        int used = flashcardService.minutesSince(member.getId(), dayStart);
        for (LearnSession session : sessionRepository.findByMemberAndStartedAtGreaterThanEqual(member, dayStart)) {
            if (session.getEndedAt() == null) {
                used += session.getMinutes();
            } else {
                long seconds = Math.max(0, Duration.between(session.getStartedAt(), session.getEndedAt()).getSeconds());
                used += (int) Math.min(session.getMinutes(), Math.max(1, (seconds + 59) / 60));
            }
        }
        return used;
    }

    private void replaceLimits(Family family, List<LearnMemberLimitDto> limits) {
        Set<UUID> seen = new HashSet<>();
        for (LearnMemberLimitDto limit : limits) {
            familyMemberRepository.findById(limit.memberId())
                    .filter(m -> m.getFamily().getId().equals(family.getId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Family Member", limit.memberId()));
            if (!seen.add(limit.memberId())) {
                throw new BadRequestException("Each kid can have one limit.");
            }
        }
        limitRepository.deleteByFamilyId(family.getId());
        limitRepository.flush();
        for (LearnMemberLimitDto limit : limits) {
            LearnMemberLimit row = new LearnMemberLimit();
            row.setMemberId(limit.memberId());
            row.setFamilyId(family.getId());
            row.setDailyMinutes(limit.dailyMinutes());
            limitRepository.save(row);
        }
    }

    private LearnSettings settingsOf(Family family) {
        return settingsRepository.findById(family.getId()).orElseGet(() -> {
            LearnSettings defaults = new LearnSettings();
            defaults.setFamilyId(family.getId());
            return defaults;
        });
    }
}
