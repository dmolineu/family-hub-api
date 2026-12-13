package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.ChoreActivityRequest;
import com.familyhub.demo.dto.ChoreActivityResponse;
import com.familyhub.demo.dto.ChoreApprovalRequest;
import com.familyhub.demo.dto.ChoreApprovalResultResponse;
import com.familyhub.demo.dto.ChoreBoardResponse;
import com.familyhub.demo.dto.ChorePointsResponse;
import com.familyhub.demo.dto.ChoreCurrentPeriodStateResponse;
import com.familyhub.demo.dto.ChoreTemplateResponse;
import com.familyhub.demo.dto.CreateChoreTemplateRequest;
import com.familyhub.demo.dto.UpdateChoreTemplateRequest;
import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.PointRequestCancelRequest;
import com.familyhub.demo.dto.PointRequestCreateRequest;
import com.familyhub.demo.dto.PointRequestDecisionRequest;
import com.familyhub.demo.dto.PointRequestDecisionResultResponse;
import com.familyhub.demo.dto.PointRequestResponse;
import com.familyhub.demo.dto.PointsAdjustmentRequest;
import com.familyhub.demo.dto.PendingApprovalCountResponse;
import com.familyhub.demo.dto.PendingChoreApprovalResponse;
import com.familyhub.demo.dto.UpdateCurrentPeriodCompletionRequest;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.ChoreApprovalService;
import com.familyhub.demo.service.ChoreService;
import com.familyhub.demo.service.ParentPinService;
import com.familyhub.demo.service.PointRequestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/chores")
@RequiredArgsConstructor
public class ChoreController {
    private final ChoreService choreService;
    private final ChoreApprovalService choreApprovalService;
    private final PointRequestService pointRequestService;
    @Autowired(required = false)
    private ParentPinService parentPinService;

    @GetMapping("/board")
    public ResponseEntity<ApiResponse<ChoreBoardResponse>> getBoard(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(choreService.getBoard(family), ""));
    }

    @PostMapping("/templates")
    public ResponseEntity<ApiResponse<List<ChoreTemplateResponse>>> createTemplates(
            @Valid @RequestBody CreateChoreTemplateRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        if (parentPinService != null) {
            parentPinService.requireParentPassIfConfigured(family, parentPass);
        }
        // One request can create a chore for several members (or one unassigned chore),
        // so there is no single Location to point at.
        List<ChoreTemplateResponse> response = choreService.createTemplates(request, family);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(response, "Chore template created successfully"));
    }

    @PatchMapping("/templates/{id}")
    public ResponseEntity<ApiResponse<ChoreTemplateResponse>> updateTemplate(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateChoreTemplateRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass
    ) {
        if (parentPinService != null) {
            parentPinService.requireParentPassIfConfigured(family, parentPass);
        }
        return ResponseEntity.ok(new ApiResponse<>(
                choreService.updateTemplate(id, request, family),
                "Chore template updated successfully"
        ));
    }

    @PutMapping("/templates/{id}/current-period-completion")
    public ResponseEntity<ApiResponse<ChoreCurrentPeriodStateResponse>> completeCurrentPeriod(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCurrentPeriodCompletionRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                choreService.completeCurrentPeriod(id, request, family),
                "Chore completion updated successfully"
        ));
    }

    @DeleteMapping("/templates/{id}/current-period-completion")
    public ResponseEntity<ApiResponse<ChoreCurrentPeriodStateResponse>> uncompleteCurrentPeriod(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCurrentPeriodCompletionRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                choreService.uncompleteCurrentPeriod(id, request, family),
                "Chore completion updated successfully"
        ));
    }

    /** How many kids' chores wait for a parent (no details; drives the button). */
    @GetMapping("/approvals/count")
    public ResponseEntity<ApiResponse<PendingApprovalCountResponse>> countPendingApprovals(
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.countPending(family), ""));
    }

    /** The waiting chores themselves, for a parent who has entered their PIN. */
    @PostMapping("/approvals/pending")
    public ResponseEntity<ApiResponse<List<PendingChoreApprovalResponse>>> listPendingApprovals(
            @Valid @RequestBody ParentPinRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.listPending(family, request), ""));
    }

    /** A parent approves and rejects waiting chores with their own PIN. */
    @PostMapping("/approvals")
    public ResponseEntity<ApiResponse<ChoreApprovalResultResponse>> decideApprovals(
            @Valid @RequestBody ChoreApprovalRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.decide(family, request), "Chores decided"));
    }

    /** Every member's points balance. */
    @GetMapping("/points")
    public ResponseEntity<ApiResponse<List<ChorePointsResponse>>> getPoints(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.points(family), ""));
    }

    /**
     * A parent gives or takes away points by hand with their own PIN.
     *
     * @return the member's balance after the change
     */
    @PostMapping("/points/adjust")
    public ResponseEntity<ApiResponse<ChorePointsResponse>> adjustPoints(
            @Valid @RequestBody PointsAdjustmentRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.adjust(family, request), "Points changed"));
    }

    /** The chore log; a POST so the parent's PIN stays out of URLs and access logs. */
    @PostMapping("/activity")
    public ResponseEntity<ApiResponse<List<ChoreActivityResponse>>> getActivity(
            @Valid @RequestBody ChoreActivityRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(choreApprovalService.activity(family, request), ""));
    }

    /** Waiting ad-hoc point requests (no PIN needed so kids can see and take back their own asks). */
    @GetMapping("/point-requests")
    public ResponseEntity<ApiResponse<List<PointRequestResponse>>> listPointRequests(
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(pointRequestService.listPending(family), ""));
    }

    /** A member submits an ad-hoc point request; awards no points until a parent approves it. */
    @PostMapping("/point-requests")
    public ResponseEntity<ApiResponse<PointRequestResponse>> submitPointRequest(
            @Valid @RequestBody PointRequestCreateRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(pointRequestService.submit(family, request), "Point request sent"));
    }

    /** The member who submitted a point request takes it back before a parent decides. */
    @PostMapping("/point-requests/{id}/cancel")
    public ResponseEntity<Void> cancelPointRequest(
            @PathVariable UUID id,
            @Valid @RequestBody PointRequestCancelRequest request,
            @AuthenticationPrincipal Family family
    ) {
        pointRequestService.cancel(family, id, request);
        return ResponseEntity.noContent().build();
    }

    /** A parent approves and/or declines waiting point requests with their own PIN. */
    @PostMapping("/point-requests/decide")
    public ResponseEntity<ApiResponse<PointRequestDecisionResultResponse>> decidePointRequests(
            @Valid @RequestBody PointRequestDecisionRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(pointRequestService.decide(family, request), ""));
    }
}
