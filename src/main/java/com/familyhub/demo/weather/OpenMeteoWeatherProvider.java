package com.familyhub.demo.weather;

import com.familyhub.demo.config.WeatherProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Open-Meteo implementation: free for non-commercial use, no key, JSON over HTTPS. */
@Component
public class OpenMeteoWeatherProvider implements WeatherProvider {
    /** A US ZIP code, alone or ZIP+4. */
    private static final Pattern ZIP_CODE = Pattern.compile("\\b\\d{5}(?:-\\d{4})?\\b");

    private final RestClient restClient;
    private final WeatherProperties properties;

    @Autowired
    public OpenMeteoWeatherProvider(WeatherProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties);
    }

    /** Short timeouts: a slow weather service must never hold up the Home screen. */
    private static ClientHttpRequestFactory requestFactory(WeatherProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    OpenMeteoWeatherProvider(RestClient restClient, WeatherProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Finds a place by what a parent typed, trying the other ways of writing it
     * (see {@link #searchForms}) when the typed form finds nothing.
     */
    @Override
    public Optional<GeoLocation> geocode(String query) {
        for (String candidate : searchForms(query)) {
            Optional<GeoLocation> found = search(candidate);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /**
     * The ways to ask for a place, as typed first. Open-Meteo matches "Omaha, NE"
     * but neither "Omaha NE" nor "Omaha, NE 68102" (seen 2026-12-11, when the
     * family could not add Omaha): a ZIP code is then tried alone, and words
     * without a comma are tried with one before the last word or two, for a
     * state like "NE" or "New York". Each form is asked only once.
     */
    static List<String> searchForms(String query) {
        Set<String> forms = new LinkedHashSet<>();
        String typed = query.trim().replaceAll("\\s+", " ");
        forms.add(typed);

        Matcher zip = ZIP_CODE.matcher(typed);
        String rest = typed;
        if (zip.find()) {
            forms.add(zip.group());
            rest = (typed.substring(0, zip.start()) + typed.substring(zip.end()))
                    .replaceAll("\\s+", " ").replaceAll("[\\s,]+$", "").trim();
            if (!rest.isEmpty()) {
                forms.add(rest);
            }
        }

        if (!rest.contains(",")) {
            String[] words = rest.split(" ");
            for (int stateWords = 1; stateWords <= 2 && stateWords < words.length; stateWords++) {
                int split = words.length - stateWords;
                forms.add(String.join(" ", Arrays.copyOfRange(words, 0, split))
                        + ", " + String.join(" ", Arrays.copyOfRange(words, split, words.length)));
            }
        }
        return List.copyOf(forms);
    }

    private Optional<GeoLocation> search(String name) {
        // Template variables are encoded strictly ("San Diego" -> San%20Diego).
        JsonNode body = restClient.get()
                .uri(properties.getGeocodingUrl() + "?name={name}&count=1&language=en&format=json", name)
                .retrieve()
                .body(JsonNode.class);
        JsonNode results = body == null ? null : body.path("results");
        if (results == null || !results.isArray() || results.isEmpty()) {
            return Optional.empty();
        }
        JsonNode first = results.get(0);
        return Optional.of(new GeoLocation(
                first.path("name").asString(),
                textOrNull(first, "admin1"),
                textOrNull(first, "country"),
                first.path("latitude").asDouble(),
                first.path("longitude").asDouble(),
                textOrNull(first, "timezone")
        ));
    }

    @Override
    public Forecast forecast(double latitude, double longitude, String timezone) {
        JsonNode body = restClient.get()
                .uri(properties.getForecastUrl()
                                + "?latitude={lat}&longitude={lon}"
                                + "&current=temperature_2m,weather_code,is_day"
                                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                                + "&temperature_unit=fahrenheit&timezone={tz}&forecast_days={days}",
                        latitude, longitude, timezone, properties.getForecastDays())
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            throw new IllegalStateException("Empty forecast response");
        }

        JsonNode current = body.path("current");
        Forecast.CurrentConditions conditions = new Forecast.CurrentConditions(
                current.path("temperature_2m").asDouble(),
                current.path("weather_code").asInt(),
                current.path("is_day").asInt() == 1
        );

        // Daily values are parallel arrays indexed like daily.time.
        JsonNode daily = body.path("daily");
        JsonNode dates = daily.path("time");
        List<Forecast.DailyForecast> days = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            JsonNode chance = daily.path("precipitation_probability_max").path(i);
            days.add(new Forecast.DailyForecast(
                    LocalDate.parse(dates.get(i).asString()),
                    daily.path("weather_code").path(i).asInt(),
                    daily.path("temperature_2m_max").path(i).asDouble(),
                    daily.path("temperature_2m_min").path(i).asDouble(),
                    chance.isMissingNode() || chance.isNull() ? null : chance.asInt()
            ));
        }
        return new Forecast(Instant.now(), conditions, List.copyOf(days));
    }

    @Override
    public DetailedForecast detailedForecast(double latitude, double longitude) {
        // timezone=auto: a saved place's times are its own (Omaha in Central time), and
        // forecast_hours counts from the current hour rather than from midnight.
        JsonNode body = restClient.get()
                .uri(properties.getForecastUrl()
                                + "?latitude={lat}&longitude={lon}"
                                + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,"
                                + "wind_gusts_10m,wind_direction_10m,uv_index,precipitation,weather_code,is_day"
                                + "&hourly=temperature_2m,weather_code,is_day,precipitation_probability"
                                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,"
                                + "precipitation_sum,uv_index_max,wind_speed_10m_max,sunrise,sunset"
                                + "&temperature_unit=fahrenheit&wind_speed_unit=mph&precipitation_unit=inch"
                                + "&timezone=auto&forecast_days={days}&forecast_hours={hours}",
                        latitude, longitude, properties.getDetailDays(), properties.getDetailHours())
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            throw new IllegalStateException("Empty forecast response");
        }

        JsonNode current = body.path("current");
        DetailedForecast.Current now = new DetailedForecast.Current(
                current.path("temperature_2m").asDouble(),
                current.path("apparent_temperature").asDouble(),
                current.path("relative_humidity_2m").asInt(),
                current.path("wind_speed_10m").asDouble(),
                current.path("wind_gusts_10m").asDouble(),
                current.path("wind_direction_10m").asInt(),
                current.path("uv_index").asDouble(),
                current.path("precipitation").asDouble(),
                current.path("weather_code").asInt(),
                current.path("is_day").asInt() == 1
        );

        JsonNode hourly = body.path("hourly");
        JsonNode hourTimes = hourly.path("time");
        List<DetailedForecast.Hour> hours = new ArrayList<>();
        for (int i = 0; i < hourTimes.size(); i++) {
            hours.add(new DetailedForecast.Hour(
                    LocalDateTime.parse(hourTimes.get(i).asString()),
                    hourly.path("temperature_2m").path(i).asDouble(),
                    hourly.path("weather_code").path(i).asInt(),
                    hourly.path("is_day").path(i).asInt() == 1,
                    intOrNull(hourly.path("precipitation_probability").path(i))
            ));
        }

        JsonNode daily = body.path("daily");
        JsonNode dates = daily.path("time");
        List<DetailedForecast.Day> days = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            days.add(new DetailedForecast.Day(
                    LocalDate.parse(dates.get(i).asString()),
                    daily.path("weather_code").path(i).asInt(),
                    daily.path("temperature_2m_max").path(i).asDouble(),
                    daily.path("temperature_2m_min").path(i).asDouble(),
                    intOrNull(daily.path("precipitation_probability_max").path(i)),
                    daily.path("precipitation_sum").path(i).asDouble(),
                    daily.path("uv_index_max").path(i).asDouble(),
                    daily.path("wind_speed_10m_max").path(i).asDouble(),
                    dateTimeOrNull(daily.path("sunrise").path(i)),
                    dateTimeOrNull(daily.path("sunset").path(i))
            ));
        }
        return new DetailedForecast(Instant.now(), textOrNull(body, "timezone"), now, List.copyOf(hours), List.copyOf(days));
    }

    private static Integer intOrNull(JsonNode value) {
        return value.isMissingNode() || value.isNull() ? null : value.asInt();
    }

    /** Polar days have no sunrise or sunset; Open-Meteo sends null or nothing then. */
    private static LocalDateTime dateTimeOrNull(JsonNode value) {
        return value.isMissingNode() || value.isNull() ? null : LocalDateTime.parse(value.asString());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asString();
    }
}
