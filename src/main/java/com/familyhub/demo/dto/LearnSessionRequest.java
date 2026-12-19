package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Starting time on a Learn site; a parent's own session carries that parent's PIN, and a
 * parent can lift a kid's daily limit with {@code parentOverride}, {@code approverMemberId}
 * and {@code pin}.
 */
public record LearnSessionRequest(
        @NotNull(message = "Choose who is learning") UUID memberId,
        @NotNull(message = "Choose a site") UUID siteId,
        @NotNull(message = "Choose how long") Integer minutes,
        String pin,
        UUID approverMemberId,
        Boolean parentOverride
) {
    /** True when a parent is giving a kid extra Learn time past today's limit. */
    public boolean isParentOverride() {
        return Boolean.TRUE.equals(parentOverride);
    }
}
