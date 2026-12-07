package com.familyhub.demo.dto;

/**
 * How many things wait for a parent, safe to show anyone (no details): kids' chores,
 * asks for rewards, and ad-hoc point requests.
 */
public record PendingApprovalCountResponse(long count, long rewardRequests, long pointRequests) {

    /** Chores only, the shape before the rewards shop. */
    public PendingApprovalCountResponse(long count) {
        this(count, 0, 0);
    }

    /** Chores + rewards, the shape before ad-hoc point requests. */
    public PendingApprovalCountResponse(long count, long rewardRequests) {
        this(count, rewardRequests, 0);
    }
}
