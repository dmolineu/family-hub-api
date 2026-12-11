package com.familyhub.demo.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * The Weather screen for one place. Whole degrees Fahrenheit and mph, inches of rain;
 * times are the place's own local times (its zone is {@link #timezone}).
 */
public record WeatherDetailResponse(
        String location,
        String timezone,
        Instant updatedAt,
        Current current,
        List<Hour> hourly,
        List<Day> daily
) {
    /** Conditions now; the wind direction is a compass point ("NW"). */
    public record Current(
            int temperature,
            int feelsLike,
            int humidity,
            int windSpeed,
            int windGusts,
            String windDirection,
            int uvIndex,
            double precipitation,
            int weatherCode,
            String description,
            boolean isDay
    ) {}

    /** One of the next 24 hours. */
    public record Hour(LocalDateTime time, int temperature, int weatherCode, String description, boolean isDay,
                       Integer precipitationChance) {}

    /** One of the next seven days. */
    public record Day(
            LocalDate date,
            int weatherCode,
            String description,
            int high,
            int low,
            Integer precipitationChance,
            double precipitationSum,
            int uvIndexMax,
            int windSpeedMax,
            LocalTime sunrise,
            LocalTime sunset
    ) {}
}
