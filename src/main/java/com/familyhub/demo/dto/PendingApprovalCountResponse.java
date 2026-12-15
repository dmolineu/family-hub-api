package com.familyhub.demo.dto;

/**
 * How many things wait for a parent, safe to show anyone (no details): kids' chores,
 * asks for rewards, ad-hoc point requests, and movies asked for on Movie Night.
 */
public record PendingApprovalCountResponse(long count, long rewardRequests, long pointRequests, long movieAsks) {

    /** Chores only, the shape before the rewards shop. */
    public PendingApprovalCountResponse(long count) {
        this(count, 0, 0, 0);
    }

    /** Chores + rewards, the shape before ad-hoc point requests. */
    public PendingApprovalCountResponse(long count, long rewardRequests) {
        this(count, rewardRequests, 0, 0);
    }

    /** Everything that waits for a parent, whatever its kind. */
    public long total() {
        return count + rewardRequests + pointRequests + movieAsks;
    }
}
