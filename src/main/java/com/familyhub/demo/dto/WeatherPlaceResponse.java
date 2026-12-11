package com.familyhub.demo.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

/**
 * A place on the Weather screen. The family's default has no id (it lives on the family)
 * and comes first.
 */
public record WeatherPlaceResponse(
        UUID id,
        String name,
        @JsonProperty("isDefault") boolean isDefault
) {
}
