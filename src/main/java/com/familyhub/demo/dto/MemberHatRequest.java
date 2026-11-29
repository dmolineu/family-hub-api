package com.familyhub.demo.dto;

import jakarta.validation.constraints.Size;

/** The hat a member wears over their picture: one the app draws, or null for none. */
public record MemberHatRequest(
        @Size(max = 20, message = "A hat name is 20 characters or less")
        String hat
) {
}
