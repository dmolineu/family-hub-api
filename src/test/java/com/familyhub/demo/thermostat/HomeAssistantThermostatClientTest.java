package com.familyhub.demo.thermostat;

import com.familyhub.demo.config.HomeAssistantProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Home Assistant's REST API as its ecobee part fills it in (2026.12): one climate entity,
 * a temperature sensor of its own, and one per room sensor.
 */
class HomeAssistantThermostatClientTest {
    private static final String STATES = "http://ha.test:8123/api/states";
    private MockRestServiceServer server;
    private HomeAssistantThermostatClient client;

    @BeforeEach
    void setUp() {
        HomeAssistantProperties properties = new HomeAssistantProperties();
        properties.setUrl("http://ha.test:8123/");
        properties.setToken("ha-token");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HomeAssistantThermostatClient(builder.build(), properties);
    }

    @Test
    void readsTheThermostatAndItsRooms() {
        answer("""
                [{"entity_id": "weather.hall", "state": "sunny", "attributes": {"temperature": 64}},
                 {"entity_id": "climate.hall", "state": "heat", "attributes": {
                   "hvac_modes": ["heat_cool", "heat", "cool", "off"],
                   "preset_modes": ["Home Peak", "away", "home", "sleep", "away_indefinitely"],
                   "temperature_unit": "°F", "current_temperature": 69.4, "temperature": 71.0,
                   "target_temp_high": null, "target_temp_low": null, "current_humidity": 55,
                   "hvac_action": "heating", "preset_mode": "temp", "friendly_name": "Hall Thermostat",
                   "available_sensors": ["Attic (d1)", "Hall Thermostat (d2)", "Living Room Thermometer (d3)"]}},
                 {"entity_id": "sensor.freezer", "state": "3.0", "attributes": {
                   "device_class": "temperature", "friendly_name": "Freezer Temperature"}},
                 {"entity_id": "sensor.hall_temperature", "state": "68.8", "attributes": {
                   "device_class": "temperature", "friendly_name": "Hall Thermostat Temperature"}},
                 {"entity_id": "sensor.hall_humidity", "state": "55", "attributes": {
                   "device_class": "humidity", "friendly_name": "Hall Thermostat Humidity"}},
                 {"entity_id": "sensor.living", "state": "71.7", "attributes": {
                   "device_class": "temperature", "friendly_name": "Living Room Thermometer Temperature"}},
                 {"entity_id": "sensor.attic", "state": "unavailable", "attributes": {
                   "device_class": "temperature", "friendly_name": "Attic Temperature"}}]""");

        ThermostatReading reading = client.read().orElseThrow();

        assertThat(reading.entityId()).isEqualTo("climate.hall");
        assertThat(reading.online()).isTrue();
        assertThat(reading.temperature()).isEqualTo(69.4);
        assertThat(reading.humidity()).isEqualTo(55);
        assertThat(reading.mode()).isEqualTo("heat");
        assertThat(reading.modes()).containsExactly("auto", "heat", "cool", "off");
        assertThat(reading.action()).isEqualTo("heating");
        assertThat(reading.target()).isEqualTo(71.0);
        assertThat(reading.targetLow()).isNull();
        assertThat(reading.targetHigh()).isNull();
        assertThat(reading.preset()).isEqualTo("temp");
        assertThat(reading.presets()).contains("away", "home", "sleep");
        // Only the thermostat's room sensors: not its own, nor another device's (a freezer
        // would raise the cold alert). One without a reading stays, empty.
        assertThat(reading.rooms()).containsExactly(
                new ThermostatReading.Room("Attic", null),
                new ThermostatReading.Room("Living Room", 71.7));
        server.verify();
    }

    @Test
    void autoHasTwoTargets() {
        answer("""
                [{"entity_id": "climate.hall", "state": "heat_cool", "attributes": {
                   "hvac_modes": ["heat_cool"], "temperature": null, "target_temp_low": 66.0,
                   "target_temp_high": 75.0, "friendly_name": "Hall"}}]""");

        ThermostatReading reading = client.read().orElseThrow();
        assertThat(reading.mode()).isEqualTo("auto");
        assertThat(reading.target()).isNull();
        assertThat(reading.targetLow()).isEqualTo(66.0);
        assertThat(reading.targetHigh()).isEqualTo(75.0);
    }

    @Test
    void anUnavailableThermostatIsOffline() {
        answer("""
                [{"entity_id": "climate.hall", "state": "unavailable", "attributes": {"friendly_name": "Hall"}}]""");

        ThermostatReading reading = client.read().orElseThrow();
        assertThat(reading.online()).isFalse();
        assertThat(reading.mode()).isNull();
        assertThat(reading.temperature()).isNull();
    }

    @Test
    void noThermostatIsNoReading() {
        answer("[{\"entity_id\": \"weather.hall\", \"state\": \"sunny\", \"attributes\": {}}]");
        assertThat(client.read()).isEmpty();
    }

    @Test
    void celsiusIsNotReadAsFahrenheit() {
        answer("""
                [{"entity_id": "climate.hall", "state": "heat", "attributes": {
                   "temperature_unit": "°C", "current_temperature": 20.5, "friendly_name": "Hall"}}]""");
        assertThat(client.read()).isEmpty();
    }

    @Test
    void sendsOneTarget() {
        expectCall("climate/set_temperature", "{\"entity_id\": \"climate.hall\", \"temperature\": 70.0}");
        client.setTarget("climate.hall", 70);
        server.verify();
    }

    @Test
    void sendsBothEndsForAuto() {
        expectCall("climate/set_temperature",
                "{\"entity_id\": \"climate.hall\", \"target_temp_low\": 66.0, \"target_temp_high\": 75.0}");
        client.setRange("climate.hall", 66, 75);
        server.verify();
    }

    @Test
    void sendsTheModeInHomeAssistantsWords() {
        expectCall("climate/set_hvac_mode", "{\"entity_id\": \"climate.hall\", \"hvac_mode\": \"heat_cool\"}");
        expectCall("climate/set_hvac_mode", "{\"entity_id\": \"climate.hall\", \"hvac_mode\": \"off\"}");
        client.setMode("climate.hall", "auto");
        client.setMode("climate.hall", "off");
        server.verify();
    }

    @Test
    void sendsThePreset() {
        expectCall("climate/set_preset_mode", "{\"entity_id\": \"climate.hall\", \"preset_mode\": \"away\"}");
        client.setPreset("climate.hall", "away");
        server.verify();
    }

    @Test
    void goesBackToTheSchedulePastEveryHold() {
        expectCall("ecobee/resume_program", "{\"entity_id\": \"climate.hall\", \"resume_all\": true}");
        client.resumeSchedule("climate.hall");
        server.verify();
    }

    @Test
    void aRefusalIsAnError() {
        server.expect(requestTo(STATES)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> client.read()).isInstanceOf(RestClientException.class);
    }

    private void answer(String states) {
        server.expect(requestTo(STATES))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer ha-token"))
                .andRespond(withSuccess(states, MediaType.APPLICATION_JSON));
    }

    private void expectCall(String service, String body) {
        server.expect(requestTo("http://ha.test:8123/api/services/" + service))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer ha-token"))
                .andExpect(content().json(body, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    }
}
