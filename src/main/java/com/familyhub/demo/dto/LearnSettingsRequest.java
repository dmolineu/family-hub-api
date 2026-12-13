package com.familyhub.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.List;

/**
 * A parent changing Learn's settings (the parent's unlock travels in the
 * {@code X-Parent-Pass} header). Each field left out keeps its value; {@code memberLimits},
 * when sent, replaces every kid's own limit (an empty list puts them all back on the
 * family's).
 */
public record LearnSettingsRequest(
        Boolean enabled,
        Boolean costsPoints,
        @Min(value = 1, message = "A block costs 1 to 100 points") @Max(value = 100, message = "A block costs 1 to 100 points")
        Integer pointsPerBlock,
        @Min(value = 1, message = "A block is 1 to 60 minutes") @Max(value = 60, message = "A block is 1 to 60 minutes")
        Integer blockMinutes,
        Boolean dailyCapEnabled,
        @Min(value = 1, message = "A daily limit is 1 to 600 minutes") @Max(value = 600, message = "A daily limit is 1 to 600 minutes")
        Integer dailyCapMinutes,
        List<@Valid LearnMemberLimitDto> memberLimits
) {
}
