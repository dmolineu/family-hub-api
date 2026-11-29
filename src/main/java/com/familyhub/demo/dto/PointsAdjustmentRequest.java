package com.familyhub.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * A parent giving (positive) or taking away (negative) points by hand, with their own
 * PIN in the body so it never appears in a URL or an access log.
 */
public record PointsAdjustmentRequest(
        @NotNull(message = "Choose which parent this is")
        UUID approverMemberId,

        @NotBlank(message = "Enter your PIN")
        String pin,

        @NotNull(message = "Choose whose points change")
        UUID memberId,

        /** The change: positive gives, negative takes away; never zero. */
        @Min(value = -10_000, message = "Change points by 10,000 at most")
        @Max(value = 10_000, message = "Change points by 10,000 at most")
        int points,

        @Size(max = 200, message = "Keep the reason to 200 characters")
        String reason
) {
}
