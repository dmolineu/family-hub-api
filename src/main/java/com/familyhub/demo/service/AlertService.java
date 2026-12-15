package com.familyhub.demo.service;

import com.familyhub.demo.dto.AlertsSummaryResponse;
import com.familyhub.demo.dto.AlertsSummaryResponse.AlertItem;
import com.familyhub.demo.dto.AlertsSummaryResponse.MemberProgress;
import com.familyhub.demo.dto.ChoreAssigneeGroupResponse;
import com.familyhub.demo.dto.ChoreBoardResponse;
import com.familyhub.demo.dto.ChorePointsResponse;
import com.familyhub.demo.dto.GameSessionResponse;
import com.familyhub.demo.dto.GameSettingsResponse;
import com.familyhub.demo.dto.InboxStatusResponse;
import com.familyhub.demo.dto.PendingApprovalCountResponse;
import com.familyhub.demo.dto.RewardResponse;
import com.familyhub.demo.dto.RewardShopResponse;
import com.familyhub.demo.dto.WallMessageResponse;
import com.familyhub.demo.dto.calendar.CalendarEventResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.FamilyMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builds the live per-person (or whole-family) alert list and daily progress rings.
 * Safe to call without a parent PIN: never leaks approval details, only counts and titles.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlertService {
    private final FamilyMemberRepository familyMemberRepository;
    private final ChoreService choreService;
    private final ChoreApprovalService choreApprovalService;
    private final RewardService rewardService;
    private final GameService gameService;
    private final CalendarQueryService calendarQueryService;
    private final InboxReviewService inboxReviewService;
    private final WallMessageService wallMessageService;
    private final Clock clock;

    public AlertsSummaryResponse summarize(Family family, UUID memberId) {
        List<FamilyMember> members = familyMemberRepository.findByFamily(family);
        FamilyMember target = memberId == null ? null : members.stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst()
                .orElse(null);

        boolean includeParentAlerts = (target == null || target.getRole() == MemberRole.PARENT);
        boolean viewingKid = (target != null && target.getRole() == MemberRole.KID);

        ChoreBoardResponse board = choreService.getBoard(family);
        PendingApprovalCountResponse pending = choreApprovalService.countPending(family);
        List<ChorePointsResponse> balances = choreApprovalService.points(family);
        RewardShopResponse shop = rewardService.shop(family);
        GameSettingsResponse gameSettings = gameService.settings(family);
        List<GameSessionResponse> activeGames = gameService.active(family);
        InboxStatusResponse inbox = inboxReviewService.status(family);
        List<WallMessageResponse> messages = wallMessageService.active(family);

        Map<UUID, ChoreAssigneeGroupResponse.Summary> choreSummaryByMember = new HashMap<>();
        if (board.today() != null && board.today().assignees() != null) {
            for (ChoreAssigneeGroupResponse group : board.today().assignees()) {
                if (group.member() != null) {
                    choreSummaryByMember.put(group.member().id(), group.summary());
                }
            }
        }

        Map<UUID, Integer> pointsByMember = new HashMap<>();
        for (ChorePointsResponse cp : balances) {
            pointsByMember.put(cp.memberId(), cp.points());
        }

        Map<UUID, Integer> heldByMember = new HashMap<>();
        for (var waiting : shop.waiting()) {
            if (waiting.memberId() != null) {
                heldByMember.merge(waiting.memberId(), waiting.points(), Integer::sum);
            }
        }

        List<MemberProgress> progressList = new ArrayList<>();
        for (FamilyMember member : members) {
            ChoreAssigneeGroupResponse.Summary s = choreSummaryByMember.get(member.getId());
            int done = s == null ? 0 : s.completed();
            int total = s == null ? 0 : s.total();
            int remaining = s == null ? 0 : s.remaining();
            int availableStars = Math.max(0,
                    pointsByMember.getOrDefault(member.getId(), 0) - heldByMember.getOrDefault(member.getId(), 0));
            boolean rewardGoal = canClaimAnyReward(member.getId(), availableStars, shop.rewards());
            boolean gamesUnlocked = gameSettings.enabled()
                    && member.getRole() == MemberRole.KID
                    && (!gameSettings.choresFirst() || remaining == 0)
                    && (gameSettings.pointsPerBlock() <= 0 || availableStars >= gameSettings.pointsPerBlock());

            progressList.add(new MemberProgress(
                    member.getId(),
                    member.getName(),
                    member.getColor().toValue(),
                    member.getAvatarUrl(),
                    member.getHat(),
                    member.getRole(),
                    done,
                    total,
                    remaining,
                    availableStars,
                    rewardGoal,
                    gamesUnlocked
            ));
        }

        List<AlertItem> alerts = new ArrayList<>();
        int parentAttention = 0;
        int overflowAttention = 0;

        // 1. Parent approvals queue (chores + point requests + reward asks + movie asks)
        long totalApprovals = pending.total();
        if (includeParentAlerts && totalApprovals > 0) {
            List<String> parts = new ArrayList<>();
            if (pending.count() > 0) parts.add(pending.count() + " chore" + (pending.count() == 1 ? "" : "s"));
            if (pending.pointRequests() > 0) parts.add(pending.pointRequests() + " point request" + (pending.pointRequests() == 1 ? "" : "s"));
            if (pending.rewardRequests() > 0) parts.add(pending.rewardRequests() + " reward" + (pending.rewardRequests() == 1 ? "" : "s"));
            if (pending.movieAsks() > 0) parts.add(pending.movieAsks() + " movie" + (pending.movieAsks() == 1 ? "" : "s"));
            alerts.add(new AlertItem(
                    "pending-approvals",
                    "PENDING_APPROVALS",
                    "action",
                    "PARENT",
                    totalApprovals + " waiting for parent approval",
                    String.join(" · ", parts),
                    (int) totalApprovals,
                    "OPEN_APPROVALS",
                    null
            ));
            parentAttention += (int) totalApprovals;
        }

        // 2. Pending emailed flyers / inbox imports
        if (includeParentAlerts && inbox.waiting() > 0) {
            alerts.add(new AlertItem(
                    "pending-inbox",
                    "PENDING_INBOX",
                    "action",
                    "PARENT",
                    inbox.waiting() + " emailed flyer" + (inbox.waiting() == 1 ? "" : "s") + " to review",
                    "Tap to add to calendar or dismiss",
                    (int) inbox.waiting(),
                    "OPEN_INBOX",
                    null
            ));
            parentAttention += (int) inbox.waiting();
        }

        // 3. Active game session monitor for parents
        if (includeParentAlerts && !activeGames.isEmpty()) {
            Instant now = Instant.now(clock);
            for (GameSessionResponse session : activeGames) {
                long minsLeft = session.endsAt() == null
                        ? 0
                        : Math.max(0, Duration.between(now, session.endsAt()).toMinutes());
                String detail = session.endsAt() == null
                        ? (session.game() == null ? "Active session" : session.game())
                        : minsLeft + " min left" + (session.game() != null ? " · " + session.game() : "");
                alerts.add(new AlertItem(
                        "active-game-" + session.id(),
                        "ACTIVE_GAME",
                        "info",
                        "PARENT",
                        session.memberName() + " is playing games",
                        detail,
                        1,
                        "NAVIGATE_GAMES",
                        session.memberId()
                ));
                overflowAttention++;
            }
        }

        // 4. Integration health warnings (silent unless broken)
        if (includeParentAlerts && inbox.configured() && inbox.lastError() != null && !inbox.lastError().isBlank()) {
            alerts.add(new AlertItem(
                    "inbox-health",
                    "INTEGRATION_HEALTH",
                    "warning",
                    "PARENT",
                    "Family inbox sync needs attention",
                    inbox.lastError(),
                    1,
                    "OPEN_SETTINGS",
                    null
            ));
            parentAttention++;
        }

        // 5. Remaining chores for the targeted member (or family summary if viewing Everyone)
        if (target != null) {
            MemberProgress mp = progressList.stream()
                    .filter(p -> p.memberId().equals(target.getId()))
                    .findFirst().orElse(null);
            if (mp != null && mp.choresRemaining() > 0) {
                alerts.add(new AlertItem(
                        "remaining-chores-" + target.getId(),
                        "REMAINING_CHORES",
                        "action",
                        "MEMBER",
                        mp.choresRemaining() + " chore" + (mp.choresRemaining() == 1 ? "" : "s") + " left today",
                        mp.choresDone() + " of " + mp.choresTotal() + " completed",
                        mp.choresRemaining(),
                        "NAVIGATE_CHORES",
                        target.getId()
                ));
            }
            if (mp != null && viewingKid && mp.rewardGoalReached()) {
                alerts.add(new AlertItem(
                        "reward-goal-" + target.getId(),
                        "REWARD_GOAL_REACHED",
                        "positive",
                        "KID",
                        "Reward goal reached!",
                        "You have " + mp.stars() + " stars ready to spend",
                        1,
                        "NAVIGATE_REWARDS",
                        target.getId()
                ));
                overflowAttention++;
            }
            if (mp != null && viewingKid && mp.gamesUnlocked()) {
                alerts.add(new AlertItem(
                        "games-unlocked-" + target.getId(),
                        "GAMES_UNLOCKED",
                        "positive",
                        "KID",
                        "Games unlocked!",
                        "All chores done — " + mp.stars() + " stars available",
                        1,
                        "NAVIGATE_GAMES",
                        target.getId()
                ));
                overflowAttention++;
            }
        } else {
            int familyRemaining = board.today() == null || board.today().summary() == null
                    ? 0 : board.today().summary().remaining();
            if (familyRemaining > 0) {
                alerts.add(new AlertItem(
                        "remaining-chores-family",
                        "REMAINING_CHORES",
                        "info",
                        "EVERYONE",
                        familyRemaining + " chore" + (familyRemaining == 1 ? "" : "s") + " remaining today",
                        "Tap to open the chore board",
                        familyRemaining,
                        "NAVIGATE_CHORES",
                        null
                ));
            }
        }

        // 6. Calendar: Leaving-Soon (10-90 min) & evening Tomorrow-Morning heads-up (after 18:00 local)
        addCalendarAlerts(family, target, alerts);

        // 7. Active wall messages
        if (!messages.isEmpty()) {
            WallMessageResponse latest = messages.getFirst();
            alerts.add(new AlertItem(
                    "wall-messages",
                    "WALL_MESSAGES",
                    "info",
                    "EVERYONE",
                    messages.size() == 1 ? "1 family note on the wall" : messages.size() + " family notes on the wall",
                    latest.text(),
                    messages.size(),
                    "NAVIGATE_HOME",
                    null
            ));
        }

        return new AlertsSummaryResponse(
                alerts,
                progressList,
                alerts.size(),
                parentAttention,
                overflowAttention
        );
    }

    private void addCalendarAlerts(Family family, FamilyMember target, List<AlertItem> alerts) {
        ZoneId zone = ZoneId.of(FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone()));
        Instant now = Instant.now(clock);
        ZonedDateTime localNow = now.atZone(zone);
        LocalDate today = localNow.toLocalDate();
        LocalDate tomorrow = today.plusDays(1);

        List<CalendarEventResponse> events = calendarQueryService.eventsFor(
                family, today, tomorrow, target == null ? null : target.getId());

        int tomorrowCount = 0;
        String firstTomorrowTitle = null;

        for (CalendarEventResponse ev : events) {
            if (ev.allDay()) {
                if (tomorrow.toString().equals(ev.start())) {
                    tomorrowCount++;
                    if (firstTomorrowTitle == null) firstTomorrowTitle = ev.title();
                }
                continue;
            }
            try {
                Instant start = Instant.parse(ev.start());
                long minsUntil = Duration.between(now, start).toMinutes();
                if (minsUntil >= 5 && minsUntil <= 90) {
                    String where = ev.location() != null && !ev.location().isBlank() ? " · " + ev.location() : "";
                    alerts.add(new AlertItem(
                            "leaving-soon-" + ev.occurrenceId(),
                            "LEAVING_SOON",
                            "warning",
                            "EVERYONE",
                            ev.title() + " in " + minsUntil + " min",
                            "Upcoming event" + where,
                            1,
                            "NAVIGATE_CALENDAR",
                            target == null ? null : target.getId()
                    ));
                }
                LocalDate startDay = start.atZone(zone).toLocalDate();
                if (startDay.equals(tomorrow)) {
                    tomorrowCount++;
                    if (firstTomorrowTitle == null) firstTomorrowTitle = ev.title();
                }
            } catch (Exception ignored) {
                // Non-ISO start string; skip safely.
            }
        }

        if (localNow.getHour() >= 18 && tomorrowCount > 0) {
            String detail = tomorrowCount == 1
                    ? firstTomorrowTitle
                    : firstTomorrowTitle + " and " + (tomorrowCount - 1) + " more";
            alerts.add(new AlertItem(
                    "tomorrow-heads-up",
                    "TOMORROW_HEADS_UP",
                    "info",
                    "EVERYONE",
                    "Tomorrow: " + tomorrowCount + " event" + (tomorrowCount == 1 ? "" : "s"),
                    detail,
                    tomorrowCount,
                    "NAVIGATE_CALENDAR",
                    target == null ? null : target.getId()
            ));
        }
    }

    private boolean canClaimAnyReward(UUID memberId, int availableStars, List<RewardResponse> rewards) {
        if (availableStars <= 0 || rewards == null) {
            return false;
        }
        for (RewardResponse r : rewards) {
            if (r.points() <= availableStars
                    && (r.memberIds() == null || r.memberIds().isEmpty() || r.memberIds().contains(memberId))) {
                return true;
            }
        }
        return false;
    }
}
