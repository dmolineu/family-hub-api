package com.familyhub.demo.weather;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The Weather screen's forecast, provider-neutral. Times are local to the place
 * ({@link #timezone}); temperatures Fahrenheit, wind mph, precipitation inches.
 */
public record DetailedForecast(
        Instant fetchedAt,
        String timezone,
        Current current,
        List<Hour> hourly,
        List<Day> daily
) {
    /** Conditions now. {@code windDirection} is degrees the wind comes from. */
    public record Current(
            double temperature,
            double feelsLike,
            int humidity,
            double windSpeed,
            double windGusts,
            int windDirection,
            double uvIndex,
            double precipitation,
            int weatherCode,
            boolean isDay
    ) {}

    /** One hour ahead; the chance of rain is null when the provider has none. */
    public record Hour(LocalDateTime time, double temperature, int weatherCode, boolean isDay, Integer precipitationChance) {}

    /** One day ahead. */
    public record Day(
            LocalDate date,
            int weatherCode,
            double high,
            double low,
            Integer precipitationChance,
            double precipitationSum,
            double uvIndexMax,
            double windSpeedMax,
            LocalDateTime sunrise,
            LocalDateTime sunset
    ) {}
}
