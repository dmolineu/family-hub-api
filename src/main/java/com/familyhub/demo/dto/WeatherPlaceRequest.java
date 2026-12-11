package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A parent adding a place to track: a city and state or a postal code, with their PIN. */
public record WeatherPlaceRequest(
        @NotBlank(message = "Enter a city and state, or a postal code")
        @Size(max = 120, message = "That place name is too long")
        String query,

        @NotNull(message = "Choose which parent this is")
        UUID approverMemberId,

        @NotBlank(message = "Enter your PIN")
        String pin
) {
}
