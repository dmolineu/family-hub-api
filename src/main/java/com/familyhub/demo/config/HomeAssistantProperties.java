package com.familyhub.demo.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * The household's Home Assistant, which the thermostat is read and changed through. The
 * token belongs to a Home Assistant user without admin rights and stays on this server.
 * Off until {@code url}, {@code token} and {@code familyUsername} are all set. All
 * temperatures are in °F.
 */
@ConfigurationProperties(prefix = "home-assistant")
@Configuration
@Data
public class HomeAssistantProperties {
    /** Where this server reaches Home Assistant, e.g. http://home-assistant:8123. */
    private String url = "";
    /** A long-lived access token of Home Assistant's. */
    private String token = "";
    /**
     * The username of the one family the thermostat belongs to. Anyone on the home network
     * can register another family, and one without a parent PIN would skip the PIN check.
     */
    private String familyUsername = "";
    private Duration connectTimeout = Duration.ofSeconds(3);
    /** A change goes on to the thermostat maker's servers before Home Assistant answers. */
    private Duration readTimeout = Duration.ofSeconds(20);
    /** The lowest target the hub accepts for heating (user, 2026-12-15, as the next three). */
    private double heatMin = 55;
    /** The highest target the hub accepts for heating. */
    private double heatMax = 72;
    /** The lowest target the hub accepts for cooling. */
    private double coolMin = 70;
    /** The highest target the hub accepts for cooling. */
    private double coolMax = 83;
    /** Parents are told when any reading is below this; under heatMin, or a house held there would raise it. */
    private double coldAlert = 50;
    /** Parents are told when any reading is above this. */
    private double hotAlert = 85;
    /** How long the thermostat may go without answering before parents are told. */
    private Duration offlineAlertAfter = Duration.ofMinutes(30);
    /** How often an alert is repeated while its cause lasts. */
    private Duration alertRepeat = Duration.ofHours(6);

    /** True once the address, the token and the family are all set. */
    public boolean isEnabled() {
        return notBlank(url) && notBlank(token) && notBlank(familyUsername);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
