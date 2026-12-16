package com.familyhub.demo.thermostat;

import com.familyhub.demo.config.HomeAssistantProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * An ecobee through Home Assistant's REST API. Home Assistant asks ecobee for news every
 * three minutes and right after a change; reading from it here never reaches ecobee.
 */
@Slf4j
@Component
public class HomeAssistantThermostatClient implements ThermostatClient {
    private static final String CLIMATE = "climate.";
    private static final String SENSOR = "sensor.";
    private static final String TEMPERATURE_NAME = " Temperature";
    private static final String HA_AUTO = "heat_cool";
    private static final String AUTO = "auto";
    private final RestClient restClient;
    private final HomeAssistantProperties properties;

    /**
     * Builds the client with the configured timeouts.
     *
     * @param properties where Home Assistant is and its token
     */
    @Autowired
    public HomeAssistantThermostatClient(HomeAssistantProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    HomeAssistantThermostatClient(RestClient restClient, HomeAssistantProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    private static JdkClientHttpRequestFactory requestFactory(HomeAssistantProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout()).build());
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<ThermostatReading> read() {
        JsonNode states = restClient.get()
                .uri(base() + "/api/states")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve()
                .body(JsonNode.class);
        if (states == null) {
            return Optional.empty();
        }
        for (JsonNode state : states) {
            if (state.path("entity_id").asString("").startsWith(CLIMATE)) {
                return reading(state, states);
            }
        }
        return Optional.empty();
    }

    /** {@inheritDoc} */
    @Override
    public void setTarget(String entityId, double target) {
        call("climate/set_temperature", Map.of("entity_id", entityId, "temperature", target));
    }

    /** {@inheritDoc} Both ends always go together: Home Assistant fills a missing one in wrongly. */
    @Override
    public void setRange(String entityId, double low, double high) {
        call("climate/set_temperature",
                Map.of("entity_id", entityId, "target_temp_low", low, "target_temp_high", high));
    }

    /** {@inheritDoc} */
    @Override
    public void setMode(String entityId, String mode) {
        call("climate/set_hvac_mode",
                Map.of("entity_id", entityId, "hvac_mode", AUTO.equals(mode) ? HA_AUTO : mode));
    }

    /** {@inheritDoc} */
    @Override
    public void setPreset(String entityId, String preset) {
        call("climate/set_preset_mode", Map.of("entity_id", entityId, "preset_mode", preset));
    }

    /** {@inheritDoc} */
    @Override
    public void resumeSchedule(String entityId) {
        call("ecobee/resume_program", Map.of("entity_id", entityId, "resume_all", true));
    }

    private void call(String service, Map<String, Object> data) {
        restClient.post()
                .uri(base() + "/api/services/" + service)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .body(data)
                .retrieve()
                .toBodilessEntity();
    }

    private static Optional<ThermostatReading> reading(JsonNode state, JsonNode states) {
        JsonNode attributes = state.path("attributes");
        String unit = attributes.path("temperature_unit").asString("°F");
        if (!"°F".equals(unit)) {
            // Every limit and alert here is in °F: a 20 °C house must not read as freezing.
            log.warn("Home Assistant gives temperatures in {}; the hub needs °F (its unit system: US)", unit);
            return Optional.empty();
        }
        String value = state.path("state").asString("");
        boolean online = !value.isEmpty() && !"unavailable".equals(value) && !"unknown".equals(value);
        String name = attributes.path("friendly_name").asString("Thermostat");
        return Optional.of(new ThermostatReading(
                state.path("entity_id").asString(), name, online,
                number(attributes.path("current_temperature")),
                attributes.path("current_humidity").isNumber() ? attributes.path("current_humidity").asInt() : null,
                online ? hubMode(value) : null,
                texts(attributes.path("hvac_modes")).stream().map(HomeAssistantThermostatClient::hubMode).toList(),
                text(attributes.path("hvac_action")),
                number(attributes.path("temperature")),
                number(attributes.path("target_temp_low")),
                number(attributes.path("target_temp_high")),
                text(attributes.path("preset_mode")),
                texts(attributes.path("preset_modes")),
                rooms(name, attributes.path("available_sensors"), states)));
    }

    /**
     * The thermostat's room sensors. It lists them as "Name (device id)"; each one's
     * temperature sensor is called "Name Temperature".
     */
    private static List<ThermostatReading.Room> rooms(String thermostatName, JsonNode sensors, JsonNode states) {
        Set<String> names = new HashSet<>();
        texts(sensors).forEach(sensor -> names.add(sensor.replaceFirst(" \\([^()]*\\)$", "")));
        names.remove(thermostatName);
        List<ThermostatReading.Room> rooms = new ArrayList<>();
        for (JsonNode state : states) {
            JsonNode attributes = state.path("attributes");
            String friendlyName = attributes.path("friendly_name").asString("");
            if (!state.path("entity_id").asString("").startsWith(SENSOR)
                    || !"temperature".equals(attributes.path("device_class").asString(""))
                    || !friendlyName.endsWith(TEMPERATURE_NAME)) {
                continue;
            }
            String name = friendlyName.substring(0, friendlyName.length() - TEMPERATURE_NAME.length());
            if (names.contains(name)) {
                rooms.add(new ThermostatReading.Room(name.replaceFirst(" (Thermometer|Sensor)$", ""),
                        parsed(state.path("state").asString(""))));
            }
        }
        rooms.sort(Comparator.comparing(ThermostatReading.Room::name));
        return rooms;
    }

    private static String hubMode(String haMode) {
        return HA_AUTO.equals(haMode) ? AUTO : haMode;
    }

    /** A sensor's state is text, and not a number while it gives no reading. */
    private static Double parsed(String value) {
        return value.matches("-?\\d+(\\.\\d+)?") ? Double.valueOf(value) : null;
    }

    private static Double number(JsonNode node) {
        return node.isNumber() ? node.asDouble() : null;
    }

    private static String text(JsonNode node) {
        return node.isString() ? node.asString() : null;
    }

    private static List<String> texts(JsonNode node) {
        List<String> texts = new ArrayList<>();
        node.forEach(item -> texts.add(item.asString("")));
        return texts;
    }

    private String bearer() {
        return "Bearer " + properties.getToken();
    }

    private String base() {
        String url = properties.getUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
