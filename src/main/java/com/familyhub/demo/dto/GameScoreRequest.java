package com.familyhub.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A round's score, sent by the game; whose it is comes from the session, not the request. */
public record GameScoreRequest(
        @NotBlank(message = "Say which game") @Size(max = 40) String game,
        @NotNull(message = "Send the score") @Min(0) @Max(1_000_000) Integer score
) {
}
