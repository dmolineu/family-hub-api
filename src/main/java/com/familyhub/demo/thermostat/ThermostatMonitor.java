package com.familyhub.demo.thermostat;

import com.familyhub.demo.config.HomeAssistantProperties;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.FamilyRepository;
import com.familyhub.demo.service.AlertDispatchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Tells parents when the house is too cold or too hot, or the thermostat stops answering.
 * Each is told once, again every few hours while it lasts, and afresh after it was fine.
 * What was told is kept in memory only: after a restart of this server an alert that still
 * holds is told once more, which is better than one that is missed.
 */
@Slf4j
@Component
public class ThermostatMonitor {
    /** A reading this far back inside the limits ends the alert, so hovering at a limit is one alert. */
    private static final double SETTLED = 2;
    private static final String ACTION_URL = "/?alerts=thermostat";

    private enum Alert { COLD, HOT, OFFLINE }

    private record Place(String name, double temperature) {}

    private final ThermostatClient client;
    private final HomeAssistantProperties properties;
    private final FamilyRepository families;
    private final AlertDispatchService alertDispatchService;
    private final Clock clock;
    private final Map<Alert, Instant> toldAt = new EnumMap<>(Alert.class);
    private Instant offlineSince;

    /**
     * @param client               reads the thermostat
     * @param properties           the limits, and whose thermostat it is
     * @param families             finds that family
     * @param alertDispatchService tells its parents
     * @param clock                the time now
     */
    public ThermostatMonitor(ThermostatClient client, HomeAssistantProperties properties, FamilyRepository families,
                             AlertDispatchService alertDispatchService, Clock clock) {
        this.client = client;
        this.properties = properties;
        this.families = families;
        this.alertDispatchService = alertDispatchService;
        this.clock = clock;
    }

    /** Reads the thermostat once and tells the parents what they should know. */
    @Scheduled(fixedDelayString = "${home-assistant.check-interval:PT1M}",
            initialDelayString = "${home-assistant.check-initial-delay:PT1M}")
    public synchronized void check() {
        if (!properties.isEnabled()) {
            return;
        }
        Optional<ThermostatReading> reading = read();
        if (reading.isEmpty()) {
            checkOffline();
            return;
        }
        offlineSince = null;
        toldAt.remove(Alert.OFFLINE);
        checkTemperatures(reading.get());
    }

    private Optional<ThermostatReading> read() {
        try {
            return client.read().filter(ThermostatReading::online);
        } catch (RestClientException e) {
            log.warn("Thermostat not read: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private void checkOffline() {
        Instant now = Instant.now(clock);
        if (offlineSince == null) {
            offlineSince = now;
        }
        if (!now.isBefore(offlineSince.plus(properties.getOfflineAlertAfter()))) {
            tell(Alert.OFFLINE, "The thermostat is offline",
                    "The hub has had no reading for " + properties.getOfflineAlertAfter().toMinutes()
                            + " minutes. Look at the thermostat and the Wi-Fi.");
        }
    }

    private void checkTemperatures(ThermostatReading reading) {
        List<Place> places = new ArrayList<>();
        if (reading.temperature() != null) {
            places.add(new Place(reading.name(), reading.temperature()));
        }
        reading.rooms().stream().filter(room -> room.temperature() != null)
                .forEach(room -> places.add(new Place(room.name(), room.temperature())));
        if (places.isEmpty()) {
            return;
        }
        Place coldest = places.stream().min(Comparator.comparingDouble(Place::temperature)).orElseThrow();
        Place hottest = places.stream().max(Comparator.comparingDouble(Place::temperature)).orElseThrow();
        if (coldest.temperature() < properties.getColdAlert()) {
            tell(Alert.COLD, "The house is cold", sentence(coldest));
        } else if (coldest.temperature() >= properties.getColdAlert() + SETTLED) {
            toldAt.remove(Alert.COLD);
        }
        if (hottest.temperature() > properties.getHotAlert()) {
            tell(Alert.HOT, "The house is hot", sentence(hottest));
        } else if (hottest.temperature() <= properties.getHotAlert() - SETTLED) {
            toldAt.remove(Alert.HOT);
        }
    }

    private static String sentence(Place place) {
        return place.name() + " is " + Math.round(place.temperature()) + " °F. Check the heating and cooling.";
    }

    private void tell(Alert alert, String title, String body) {
        Instant now = Instant.now(clock);
        Instant last = toldAt.get(alert);
        if (last != null && now.isBefore(last.plus(properties.getAlertRepeat()))) {
            return;
        }
        Optional<Family> family = families.findByUsername(properties.getFamilyUsername());
        if (family.isEmpty()) {
            log.warn("Thermostat alert not sent: the configured family does not exist");
            return;
        }
        toldAt.put(alert, now);
        log.warn("Thermostat alert: {}", title);
        alertDispatchService.notifyParents(family.get(), title, body, ACTION_URL,
                "familyhub-thermostat-" + alert.name().toLowerCase(Locale.ROOT));
    }
}
