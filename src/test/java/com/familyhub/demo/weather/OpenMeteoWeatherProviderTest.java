package com.familyhub.demo.weather;

import com.familyhub.demo.config.WeatherProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

class OpenMeteoWeatherProviderTest {
    private MockRestServiceServer server;
    private OpenMeteoWeatherProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        WeatherProperties properties = new WeatherProperties();
        properties.setForecastDays(2);
        provider = new OpenMeteoWeatherProvider(builder.build(), properties);
    }

    @Test
    void geocode_returnsTheFirstMatchWithRegionAndZone() {
        server.expect(requestTo(startsWith("https://geocoding-api.open-meteo.com/v1/search")))
                .andExpect(queryParam("name", "San%20Diego"))
                .andExpect(queryParam("count", "1"))
                .andRespond(withSuccess("""
                        {"results":[{"id":5391811,"name":"San Diego","latitude":32.71571,"longitude":-117.16472,
                          "country":"United States","admin1":"California","timezone":"America/Los_Angeles"}]}
                        """, MediaType.APPLICATION_JSON));

        Optional<GeoLocation> result = provider.geocode("San Diego");

        assertThat(result).isPresent();
        assertThat(result.get().displayName()).isEqualTo("San Diego, California");
        assertThat(result.get().latitude()).isEqualTo(32.71571);
        assertThat(result.get().longitude()).isEqualTo(-117.16472);
        assertThat(result.get().timezone()).isEqualTo("America/Los_Angeles");
    }

    private static final String OMAHA = """
            {"results":[{"id":5074472,"name":"Omaha","latitude":41.25626,"longitude":-95.94043,
              "country":"United States","admin1":"Nebraska","timezone":"America/Chicago"}]}
            """;
    private static final String NOTHING = "{\"generationtime_ms\":0.5}";

    private void expectSearch(String encodedName, String body) {
        server.expect(requestTo(startsWith("https://geocoding-api.open-meteo.com/v1/search")))
                .andExpect(queryParam("name", encodedName))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    @Test
    void geocode_foundAsTyped_asksOnce() {
        expectSearch("Omaha%2C%20NE", OMAHA);

        assertThat(provider.geocode("Omaha, NE")).map(GeoLocation::displayName).contains("Omaha, Nebraska");
        server.verify();
    }

    // Open-Meteo finds "Omaha, NE" but not "Omaha NE" (seen 2026-12-11, when the
    // user could not add Omaha or other places): the comma is tried for them.
    @Test
    void geocode_cityAndStateWithoutAComma_triesThemWithOne() {
        expectSearch("Omaha%20NE", NOTHING);
        expectSearch("Omaha%2C%20NE", OMAHA);

        assertThat(provider.geocode("Omaha NE")).map(GeoLocation::displayName).contains("Omaha, Nebraska");
        server.verify();
    }

    @Test
    void geocode_aTwoWordState_isTriedAfterAOneWordOne() {
        expectSearch("New%20York%20New%20York", NOTHING);
        expectSearch("New%20York%20New%2C%20York", NOTHING);
        expectSearch("New%20York%2C%20New%20York", """
                {"results":[{"id":5128581,"name":"New York","latitude":40.71427,"longitude":-74.00597,
                  "country":"United States","admin1":"New York","timezone":"America/New_York"}]}
                """);

        assertThat(provider.geocode("New York New York")).map(GeoLocation::displayName)
                .contains("New York, New York");
        server.verify();
    }

    // "Omaha, NE 68102" finds nothing, but the ZIP code alone does.
    @Test
    void geocode_aZipCodeAfterTheState_isTriedAlone() {
        expectSearch("Omaha%2C%20NE%2068102", NOTHING);
        expectSearch("68102", OMAHA);

        assertThat(provider.geocode("Omaha, NE 68102")).map(GeoLocation::displayName)
                .contains("Omaha, Nebraska");
        server.verify();
    }

    @Test
    void geocode_nothingInAnyForm_isEmpty() {
        expectSearch("Nowhere%20Land", NOTHING);
        expectSearch("Nowhere%2C%20Land", NOTHING);

        assertThat(provider.geocode("Nowhere Land")).isEmpty();
        server.verify();
    }

    @Test
    void geocode_withNoResults_isEmpty() {
        server.expect(requestTo(startsWith("https://geocoding-api.open-meteo.com/v1/search")))
                .andRespond(withSuccess("{\"generationtime_ms\":0.5}", MediaType.APPLICATION_JSON));

        assertThat(provider.geocode("zzzz")).isEmpty();
        server.verify();
    }

    @Test
    void forecast_asksForFahrenheitAndParsesCurrentAndDaily() {
        server.expect(requestTo(startsWith("https://api.open-meteo.com/v1/forecast")))
                .andExpect(queryParam("latitude", "32.7157"))
                .andExpect(queryParam("longitude", "-117.1647"))
                .andExpect(queryParam("temperature_unit", "fahrenheit"))
                .andExpect(queryParam("timezone", "America%2FLos_Angeles"))
                .andExpect(queryParam("forecast_days", "2"))
                .andRespond(withSuccess("""
                        {"current":{"time":"2026-10-23T11:00","temperature_2m":71.6,"weather_code":2,"is_day":1},
                         "daily":{"time":["2026-10-23","2026-10-24"],"weather_code":[2,63],
                                  "temperature_2m_max":[75.4,68.0],"temperature_2m_min":[60.5,58.0],
                                  "precipitation_probability_max":[10,null]}}
                        """, MediaType.APPLICATION_JSON));

        Forecast forecast = provider.forecast(32.7157, -117.1647, "America/Los_Angeles");

        assertThat(forecast.current().temperature()).isEqualTo(71.6);
        assertThat(forecast.current().weatherCode()).isEqualTo(2);
        assertThat(forecast.current().isDay()).isTrue();
        assertThat(forecast.daily()).hasSize(2);
        assertThat(forecast.daily().get(0).date()).isEqualTo(LocalDate.of(2026, 10, 23));
        assertThat(forecast.daily().get(0).high()).isEqualTo(75.4);
        assertThat(forecast.daily().get(0).precipitationChance()).isEqualTo(10);
        assertThat(forecast.daily().get(1).weatherCode()).isEqualTo(63);
        assertThat(forecast.daily().get(1).precipitationChance()).isNull();
    }

    @Test
    void detailedForecast_asksForLocalTimeImperialUnitsAndParsesEverything() {
        server.expect(requestTo(startsWith("https://api.open-meteo.com/v1/forecast")))
                .andExpect(queryParam("latitude", "41.2565"))
                .andExpect(queryParam("longitude", "-95.9345"))
                .andExpect(queryParam("timezone", "auto"))
                .andExpect(queryParam("temperature_unit", "fahrenheit"))
                .andExpect(queryParam("wind_speed_unit", "mph"))
                .andExpect(queryParam("precipitation_unit", "inch"))
                // Two weeks ahead on the Weather screen (user, 2026-12-11: at least 10, ideally 14).
                .andExpect(queryParam("forecast_days", "14"))
                .andExpect(queryParam("forecast_hours", "24"))
                .andRespond(withSuccess("""
                        {"timezone":"America/Chicago",
                         "current":{"time":"2026-12-11T15:00","temperature_2m":32.6,"apparent_temperature":25.9,
                                    "relative_humidity_2m":81,"wind_speed_10m":11.8,"wind_gusts_10m":20.6,
                                    "wind_direction_10m":312,"uv_index":1.6,"precipitation":0.02,
                                    "weather_code":71,"is_day":1},
                         "hourly":{"time":["2026-12-11T15:00","2026-12-11T16:00"],"temperature_2m":[32.6,31.2],
                                   "weather_code":[71,3],"is_day":[1,0],"precipitation_probability":[40,null]},
                         "daily":{"time":["2026-12-11"],"weather_code":[73],"temperature_2m_max":[35.9],
                                  "temperature_2m_min":[21.7],"precipitation_probability_max":[55],
                                  "precipitation_sum":[0.13],"uv_index_max":[2.7],"wind_speed_10m_max":[17.6],
                                  "sunrise":["2026-12-11T07:40"],"sunset":["2026-12-11T16:54"]}}
                        """, MediaType.APPLICATION_JSON));

        DetailedForecast forecast = provider.detailedForecast(41.2565, -95.9345);

        assertThat(forecast.timezone()).isEqualTo("America/Chicago");
        assertThat(forecast.current().temperature()).isEqualTo(32.6);
        assertThat(forecast.current().feelsLike()).isEqualTo(25.9);
        assertThat(forecast.current().humidity()).isEqualTo(81);
        assertThat(forecast.current().windSpeed()).isEqualTo(11.8);
        assertThat(forecast.current().windGusts()).isEqualTo(20.6);
        assertThat(forecast.current().windDirection()).isEqualTo(312);
        assertThat(forecast.current().uvIndex()).isEqualTo(1.6);
        assertThat(forecast.current().precipitation()).isEqualTo(0.02);
        assertThat(forecast.current().weatherCode()).isEqualTo(71);
        assertThat(forecast.current().isDay()).isTrue();
        assertThat(forecast.hourly()).hasSize(2);
        assertThat(forecast.hourly().get(0).time()).isEqualTo(LocalDateTime.of(2026, 12, 11, 15, 0));
        assertThat(forecast.hourly().get(0).precipitationChance()).isEqualTo(40);
        assertThat(forecast.hourly().get(1).isDay()).isFalse();
        assertThat(forecast.hourly().get(1).precipitationChance()).isNull();
        assertThat(forecast.daily()).hasSize(1);
        DetailedForecast.Day day = forecast.daily().get(0);
        assertThat(day.date()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(day.weatherCode()).isEqualTo(73);
        assertThat(day.high()).isEqualTo(35.9);
        assertThat(day.low()).isEqualTo(21.7);
        assertThat(day.precipitationChance()).isEqualTo(55);
        assertThat(day.precipitationSum()).isEqualTo(0.13);
        assertThat(day.uvIndexMax()).isEqualTo(2.7);
        assertThat(day.windSpeedMax()).isEqualTo(17.6);
        assertThat(day.sunrise()).isEqualTo(LocalDateTime.of(2026, 12, 11, 7, 40));
        assertThat(day.sunset()).isEqualTo(LocalDateTime.of(2026, 12, 11, 16, 54));
    }
}
