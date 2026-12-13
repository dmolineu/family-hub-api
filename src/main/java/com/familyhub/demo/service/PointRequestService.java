package com.familyhub.demo.service;

import com.familyhub.demo.dto.PointRequestCancelRequest;
import com.familyhub.demo.dto.PointRequestCreateRequest;
import com.familyhub.demo.dto.PointRequestDecisionRequest;
import com.familyhub.demo.dto.PointRequestDecisionResultResponse;
import com.familyhub.demo.dto.PointRequestResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.ChoreActivityKind;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.PointRequest;
import com.familyhub.demo.model.PointRequestStatus;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.PointRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Ad-hoc point requests submitted by kids (or any member) for tasks outside recurring
 * chores. Submitting requires no PIN and awards no points; a parent approves or declines
 * each request with their PIN. Submitting, approving, and declining all write lines to
 * the append-only chore_activity log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PointRequestService {
    private final PointRequestRepository pointRequestRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ChoreActivityLog choreActivityLog;
    private final ParentPinService parentPinService;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FamilyEventBus eventBus;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AlertDispatchService alertDispatchService;

    /** Waiting point requests, oldest first; needs no PIN so kids can see what they asked for. */
    public List<PointRequestResponse> listPending(Family family) {
        return pointRequestRepository
                .findByFamilyAndStatusOrderByRequestedAtAsc(family, PointRequestStatus.PENDING)
                .stream()
                .map(PointRequestResponse::toDto)
                .toList();
    }

    /** Submits a new point request; awards no points until a parent approves it. */
    @Transactional
    public PointRequestResponse submit(Family family, PointRequestCreateRequest request) {
        FamilyMember member = familyMemberRepository.findById(request.memberId())
                .filter(m -> m.getFamily().getId().equals(family.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.memberId()));

        String reason = request.reason().trim();
        if (reason.isEmpty()) {
            throw new BadRequestException("Tell your parent what you did.");
        }

        PointRequest entity = new PointRequest();
        entity.setFamily(family);
        entity.setMember(member);
        entity.setPoints(request.points());
        entity.setReason(reason);
        entity.setStatus(PointRequestStatus.PENDING);
        entity.setRequestedAt(Instant.now(clock));
        PointRequest saved = pointRequestRepository.save(entity);

        String requestedLabel = request.points() == 1 ? "1 point" : request.points() + " points";
        choreActivityLog.recordReward(
                family,
                reason,
                member,
                ChoreActivityKind.POINTS_REQUESTED,
                0,
                null,
                requestedLabel
        );

        log.info("Point request submitted, requestId={}, familyId={}, memberId={}, points={}",
                saved.getId(), family.getId(), member.getId(), request.points());
        if (eventBus != null) {
            eventBus.publish(family.getId(), "approvals");
            eventBus.publish(family.getId(), "alerts");
        }
        if (alertDispatchService != null) {
            alertDispatchService.notifyParents(
                    family,
                    member.getName() + " requested " + requestedLabel,
                    reason,
                    "/?alerts=approvals",
                    "familyhub-approvals"
            );
        }
        return PointRequestResponse.toDto(saved);
    }

    /** The member who submitted a waiting point request takes it back. */
    @Transactional
    public void cancel(Family family, UUID requestId, PointRequestCancelRequest request) {
        PointRequest entity = pointRequestRepository.findByIdAndFamily(requestId, family)
                .filter(r -> r.getStatus() == PointRequestStatus.PENDING)
                .orElseThrow(() -> new ResourceNotFoundException("Point request", requestId));
        if (!entity.getMember().getId().equals(request.memberId())) {
            throw new AccessDeniedException("Only the person who asked can take it back.");
        }
        entity.setStatus(PointRequestStatus.CANCELLED);
        entity.setDecidedAt(Instant.now(clock));
        pointRequestRepository.save(entity);
    }

    /**
     * A parent approves and/or declines waiting point requests with their own PIN.
     * Requests no longer waiting (cancelled, or decided on another device) are skipped.
     */
    @Transactional
    public PointRequestDecisionResultResponse decide(Family family, PointRequestDecisionRequest request) {
        Set<UUID> approve = new LinkedHashSet<>(request.approve() == null ? List.of() : request.approve());
        Set<UUID> decline = new LinkedHashSet<>(request.decline() == null ? List.of() : request.decline());
        if (approve.isEmpty() && decline.isEmpty()) {
            throw new BadRequestException("Choose at least one point request to approve or decline.");
        }
        Set<UUID> both = new HashSet<>(approve);
        both.retainAll(decline);
        if (!both.isEmpty()) {
            throw new BadRequestException("A point request cannot be approved and declined at once.");
        }

        FamilyMember parent = parentPinService.verify(family, request.approverMemberId(), request.pin());
        Instant now = Instant.now(clock);

        int approved = 0;
        for (UUID id : approve) {
            Optional<PointRequest> found = waiting(family, id);
            if (found.isEmpty()) {
                continue;
            }
            PointRequest entity = found.get();
            entity.setStatus(PointRequestStatus.APPROVED);
            entity.setDecidedAt(now);
            entity.setDecidedBy(parent);
            pointRequestRepository.save(entity);
            choreActivityLog.recordReward(
                    family,
                    entity.getReason(),
                    entity.getMember(),
                    ChoreActivityKind.POINTS_APPROVED,
                    entity.getPoints(),
                    parent,
                    null
            );
            approved++;
        }

        int declined = 0;
        String decisionReason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        for (UUID id : decline) {
            Optional<PointRequest> found = waiting(family, id);
            if (found.isEmpty()) {
                continue;
            }
            PointRequest entity = found.get();
            entity.setStatus(PointRequestStatus.DECLINED);
            entity.setDecidedAt(now);
            entity.setDecidedBy(parent);
            entity.setDecisionReason(decisionReason);
            pointRequestRepository.save(entity);
            choreActivityLog.recordReward(
                    family,
                    entity.getReason(),
                    entity.getMember(),
                    ChoreActivityKind.POINTS_DECLINED,
                    0,
                    parent,
                    decisionReason
            );
            declined++;
        }

        log.info("Point requests decided, familyId={}, parentId={}, approved={}, declined={}",
                family.getId(), parent.getId(), approved, declined);
        return new PointRequestDecisionResultResponse(approved, declined);
    }

    /** Clears pending/past point requests when restoring a family backup. */
    @Transactional
    public void deleteAll(Family family) {
        pointRequestRepository.deleteByFamily(family);
    }

    private Optional<PointRequest> waiting(Family family, UUID id) {
        return pointRequestRepository.findByIdAndFamily(id, family)
                .filter(r -> r.getStatus() == PointRequestStatus.PENDING);
    }
}
