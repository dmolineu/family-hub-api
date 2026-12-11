package com.familyhub.demo.service;

import com.familyhub.demo.config.WeatherProperties;
import com.familyhub.demo.dto.WeatherDetailResponse;
import com.familyhub.demo.dto.WeatherResponse;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.weather.DetailedForecast;
import com.familyhub.demo.weather.Forecast;
import com.familyhub.demo.weather.WeatherPlacePoint;
import com.familyhub.demo.weather.WeatherProvider;
import com.familyhub.demo.weather.WmoWeatherCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Serves the family's forecast from a short-lived cache in front of the provider, so a
 * wall display polling every minute costs Open-Meteo one request per cache period.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WeatherService {
    private final WeatherProvider weatherProvider;
    private final WeatherProperties properties;
    private final Clock clock;
    private final Map<String, CachedForecast> cache = new ConcurrentHashMap<>();
    private final Map<String, CachedDetail> detailCache = new ConcurrentHashMap<>();

    /** Empty when the family has not set a location yet. */
    public Optional<WeatherResponse> currentWeather(Family family) {
        if (family.getLatitude() == null || family.getLongitude() == null) {
            return Optional.empty();
        }
        String timezone = FamilyTimezoneResolver.resolveStoredTimezoneOrDefault(family.getTimezone());
        Forecast forecast = cachedForecast(family.getLatitude(), family.getLongitude(), timezone);
        return Optional.of(toResponse(family.getWeatherLocation(), forecast));
    }

    /**
     * The Weather screen's forecast for one place, behind the same cache period as the
     * Home card (a separate cache: the two ask Open-Meteo for different fields).
     */
    public WeatherDetailResponse detail(WeatherPlacePoint place) {
        String key = String.format("%.4f,%.4f", place.latitude(), place.longitude());
        Instant now = clock.instant();
        CachedDetail cached = detailCache.get(key);
        DetailedForecast forecast;
        if (cached != null && Duration.between(cached.fetchedAt(), now).compareTo(properties.getCacheTtl()) < 0) {
            forecast = cached.forecast();
        } else {
            try {
                forecast = weatherProvider.detailedForecast(place.latitude(), place.longitude());
                detailCache.put(key, new CachedDetail(now, forecast));
            } catch (RuntimeException ex) {
                if (cached == null) {
                    throw new ServiceUnavailableException("Weather service is unavailable right now.", ex);
                }
                log.warn("Weather provider failed; serving the cached detail from {}", cached.fetchedAt(), ex);
                forecast = cached.forecast();
            }
        }
        return toDetailResponse(place.name(), forecast);
    }

    private static final String[] COMPASS = {
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"
    };

    /** The 16-point compass name for a wind direction in degrees (each point spans 22.5°). */
    static String compass(int degrees) {
        int normalized = Math.floorMod(degrees, 360);
        return COMPASS[(int) Math.round(normalized / 22.5) % 16];
    }

    private WeatherDetailResponse toDetailResponse(String location, DetailedForecast forecast) {
        DetailedForecast.Current current = forecast.current();
        return new WeatherDetailResponse(
                location,
                forecast.timezone(),
                forecast.fetchedAt(),
                new WeatherDetailResponse.Current(
                        round(current.temperature()),
                        round(current.feelsLike()),
                        current.humidity(),
                        round(current.windSpeed()),
                        round(current.windGusts()),
                        compass(current.windDirection()),
                        round(current.uvIndex()),
                        hundredths(current.precipitation()),
                        current.weatherCode(),
                        WmoWeatherCode.describe(current.weatherCode()),
                        current.isDay()
                ),
                forecast.hourly().stream()
                        .map(hour -> new WeatherDetailResponse.Hour(
                                hour.time(),
                                round(hour.temperature()),
                                hour.weatherCode(),
                                WmoWeatherCode.describe(hour.weatherCode()),
                                hour.isDay(),
                                hour.precipitationChance()))
                        .toList(),
                forecast.daily().stream()
                        .map(day -> new WeatherDetailResponse.Day(
                                day.date(),
                                day.weatherCode(),
                                WmoWeatherCode.describe(day.weatherCode()),
                                round(day.high()),
                                round(day.low()),
                                day.precipitationChance(),
                                hundredths(day.precipitationSum()),
                                round(day.uvIndexMax()),
                                round(day.windSpeedMax()),
                                day.sunrise() == null ? null : day.sunrise().toLocalTime(),
                                day.sunset() == null ? null : day.sunset().toLocalTime()))
                        .toList()
        );
    }

    /** Rain in inches to two places, as a forecast shows it. */
    private static double hundredths(double value) {
        return Math.round(value * 100) / 100.0;
    }

    private Forecast cachedForecast(double latitude, double longitude, String timezone) {
        String key = String.format("%.4f,%.4f,%s", latitude, longitude, timezone);
        Instant now = clock.instant();
        CachedForecast cached = cache.get(key);
        if (cached != null && Duration.between(cached.fetchedAt(), now).compareTo(properties.getCacheTtl()) < 0) {
            return cached.forecast();
        }
        try {
            Forecast fresh = weatherProvider.forecast(latitude, longitude, timezone);
            cache.put(key, new CachedForecast(now, fresh));
            return fresh;
        } catch (RuntimeException ex) {
            // A stale forecast beats an empty tile; only fail when there is nothing to show.
            if (cached != null) {
                log.warn("Weather provider failed; serving the cached forecast from {}", cached.fetchedAt(), ex);
                return cached.forecast();
            }
            throw new ServiceUnavailableException("Weather service is unavailable right now.", ex);
        }
    }

    private WeatherResponse toResponse(String location, Forecast forecast) {
        return new WeatherResponse(
                location,
                forecast.fetchedAt(),
                new WeatherResponse.CurrentWeather(
                        round(forecast.current().temperature()),
                        forecast.current().weatherCode(),
                        WmoWeatherCode.describe(forecast.current().weatherCode()),
                        forecast.current().isDay()
                ),
                forecast.daily().stream()
                        .map(day -> new WeatherResponse.DailyWeather(
                                day.date(),
                                day.weatherCode(),
                                WmoWeatherCode.describe(day.weatherCode()),
                                round(day.high()),
                                round(day.low()),
                                day.precipitationChance()
                        ))
                        .toList()
        );
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }

    private record CachedForecast(Instant fetchedAt, Forecast forecast) {}

    private record CachedDetail(Instant fetchedAt, DetailedForecast forecast) {}
}
