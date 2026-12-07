package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** A parent approving and/or declining waiting point requests with their own PIN. */
public record PointRequestDecisionRequest(
        @NotNull(message = "Approver is required")
        UUID approverMemberId,
        @NotBlank(message = "PIN is required")
        String pin,
        List<UUID> approve,
        List<UUID> decline,
        @Size(max = 200, message = "Reason must be at most 200 characters")
        String reason
) {}
