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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static com.familyhub.demo.TestDataFactory.createFamily;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeatherServiceTest {
    private static final Instant NOW = Instant.parse("2026-10-23T18:00:00Z");

    @Mock
    private WeatherProvider weatherProvider;

    private MutableClock clock;
    private WeatherService weatherService;
    private Family family;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(NOW);
        WeatherProperties properties = new WeatherProperties();
        properties.setCacheTtl(Duration.ofMinutes(15));
        weatherService = new WeatherService(weatherProvider, properties, clock);
        family = createFamily();
        family.setTimezone("America/Los_Angeles");
    }

    @Test
    void currentWeather_withoutLocation_isEmptyAndAsksNothing() {
        assertThat(weatherService.currentWeather(family)).isEmpty();
        verifyNoInteractions(weatherProvider);
    }

    @Test
    void currentWeather_mapsForecastToWholeDegreesAndDescriptions() {
        givenLocation();
        when(weatherProvider.forecast(32.7157, -117.1647, "America/Los_Angeles")).thenReturn(sampleForecast());

        Optional<WeatherResponse> result = weatherService.currentWeather(family);

        assertThat(result).isPresent();
        WeatherResponse weather = result.get();
        assertThat(weather.location()).isEqualTo("San Diego, California");
        assertThat(weather.updatedAt()).isEqualTo(NOW);
        assertThat(weather.current().temperature()).isEqualTo(72);
        assertThat(weather.current().description()).isEqualTo("Partly cloudy");
        assertThat(weather.current().isDay()).isTrue();
        assertThat(weather.daily()).hasSize(2);
        assertThat(weather.daily().get(0).date()).isEqualTo(LocalDate.of(2026, 10, 23));
        assertThat(weather.daily().get(0).high()).isEqualTo(75);
        assertThat(weather.daily().get(0).low()).isEqualTo(61);
        assertThat(weather.daily().get(0).precipitationChance()).isEqualTo(10);
        assertThat(weather.daily().get(1).description()).isEqualTo("Rain");
        assertThat(weather.daily().get(1).precipitationChance()).isNull();
    }

    @Test
    void currentWeather_reusesTheForecastUntilTheCacheExpires() {
        givenLocation();
        when(weatherProvider.forecast(anyDouble(), anyDouble(), anyString())).thenReturn(sampleForecast());

        weatherService.currentWeather(family);
        clock.advance(Duration.ofMinutes(14));
        weatherService.currentWeather(family);
        verify(weatherProvider, times(1)).forecast(anyDouble(), anyDouble(), anyString());

        clock.advance(Duration.ofMinutes(2));
        weatherService.currentWeather(family);
        verify(weatherProvider, times(2)).forecast(anyDouble(), anyDouble(), anyString());
    }

    @Test
    void detail_mapsEveryFieldToWholeNumbersCompassAndDescriptions() {
        when(weatherProvider.detailedForecast(41.2565, -95.9345)).thenReturn(sampleDetail());

        WeatherDetailResponse detail = weatherService.detail(new WeatherPlacePoint("Omaha, Nebraska", 41.2565, -95.9345));

        assertThat(detail.location()).isEqualTo("Omaha, Nebraska");
        assertThat(detail.timezone()).isEqualTo("America/Chicago");
        assertThat(detail.updatedAt()).isEqualTo(NOW);
        WeatherDetailResponse.Current current = detail.current();
        assertThat(current.temperature()).isEqualTo(33);
        assertThat(current.feelsLike()).isEqualTo(26);
        assertThat(current.humidity()).isEqualTo(81);
        assertThat(current.windSpeed()).isEqualTo(12);
        assertThat(current.windGusts()).isEqualTo(21);
        assertThat(current.windDirection()).isEqualTo("NW");
        assertThat(current.uvIndex()).isEqualTo(2);
        assertThat(current.precipitation()).isEqualTo(0.02);
        assertThat(current.description()).isEqualTo("Light snow");
        assertThat(current.isDay()).isTrue();

        assertThat(detail.hourly()).hasSize(2);
        assertThat(detail.hourly().get(0).time()).isEqualTo(LocalDateTime.of(2026, 12, 11, 15, 0));
        assertThat(detail.hourly().get(0).temperature()).isEqualTo(33);
        assertThat(detail.hourly().get(0).description()).isEqualTo("Light snow");
        assertThat(detail.hourly().get(0).precipitationChance()).isEqualTo(40);
        assertThat(detail.hourly().get(1).isDay()).isFalse();
        assertThat(detail.hourly().get(1).precipitationChance()).isNull();

        assertThat(detail.daily()).hasSize(1);
        WeatherDetailResponse.Day day = detail.daily().get(0);
        assertThat(day.date()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(day.high()).isEqualTo(36);
        assertThat(day.low()).isEqualTo(22);
        assertThat(day.precipitationChance()).isEqualTo(55);
        assertThat(day.precipitationSum()).isEqualTo(0.13);
        assertThat(day.uvIndexMax()).isEqualTo(3);
        assertThat(day.windSpeedMax()).isEqualTo(18);
        assertThat(day.sunrise()).isEqualTo(LocalTime.of(7, 40));
        assertThat(day.sunset()).isEqualTo(LocalTime.of(16, 54));
    }

    @Test
    void detail_reusesTheForecastUntilTheCacheExpires() {
        when(weatherProvider.detailedForecast(anyDouble(), anyDouble())).thenReturn(sampleDetail());
        WeatherPlacePoint omaha = new WeatherPlacePoint("Omaha, Nebraska", 41.2565, -95.9345);

        weatherService.detail(omaha);
        clock.advance(Duration.ofMinutes(14));
        weatherService.detail(omaha);
        verify(weatherProvider, times(1)).detailedForecast(anyDouble(), anyDouble());

        clock.advance(Duration.ofMinutes(2));
        weatherService.detail(omaha);
        verify(weatherProvider, times(2)).detailedForecast(anyDouble(), anyDouble());
    }

    @Test
    void detail_whenTheProviderFailsWithNothingCached_isUnavailable() {
        when(weatherProvider.detailedForecast(anyDouble(), anyDouble())).thenThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> weatherService.detail(new WeatherPlacePoint("Omaha, Nebraska", 41.2565, -95.9345)))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void compass_namesSixteenPoints() {
        assertThat(WeatherService.compass(0)).isEqualTo("N");
        assertThat(WeatherService.compass(11)).isEqualTo("N");
        assertThat(WeatherService.compass(12)).isEqualTo("NNE");
        assertThat(WeatherService.compass(90)).isEqualTo("E");
        assertThat(WeatherService.compass(225)).isEqualTo("SW");
        assertThat(WeatherService.compass(315)).isEqualTo("NW");
        assertThat(WeatherService.compass(349)).isEqualTo("N");
        assertThat(WeatherService.compass(360)).isEqualTo("N");
    }

    private static DetailedForecast sampleDetail() {
        return new DetailedForecast(
                NOW,
                "America/Chicago",
                new DetailedForecast.Current(32.6, 25.9, 81, 11.8, 20.6, 312, 1.6, 0.02, 71, true),
                List.of(
                        new DetailedForecast.Hour(LocalDateTime.of(2026, 12, 11, 15, 0), 32.6, 71, true, 40),
                        new DetailedForecast.Hour(LocalDateTime.of(2026, 12, 11, 16, 0), 31.2, 3, false, null)
                ),
                List.of(new DetailedForecast.Day(LocalDate.of(2026, 12, 11), 73, 35.9, 21.7, 55, 0.13, 2.7, 17.6,
                        LocalDateTime.of(2026, 12, 11, 7, 40), LocalDateTime.of(2026, 12, 11, 16, 54)))
        );
    }

    private void givenLocation() {
        family.setWeatherLocation("San Diego, California");
        family.setLatitude(32.7157);
        family.setLongitude(-117.1647);
    }

    private static Forecast sampleForecast() {
        return new Forecast(
                NOW,
                new Forecast.CurrentConditions(71.6, 2, true),
                List.of(
                        new Forecast.DailyForecast(LocalDate.of(2026, 10, 23), 2, 75.4, 60.5, 10),
                        new Forecast.DailyForecast(LocalDate.of(2026, 10, 24), 63, 68.0, 58.0, null)
                )
        );
    }

    /** A clock the test can move forward, for the cache TTL. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
