package com.familyhub.demo.thermostat;

import com.familyhub.demo.config.HomeAssistantProperties;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.FamilyRepository;
import com.familyhub.demo.service.AlertDispatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Parents hear once when the house is below 55 or above 85 °F, or the thermostat has not
 * answered for 30 minutes; again every 6 hours while it lasts; and afresh after it was fine.
 */
class ThermostatMonitorTest {
    private static final String COLD = "The house is cold";
    private static final String HOT = "The house is hot";
    private static final String OFFLINE = "The thermostat is offline";
    private final ThermostatClient client = mock(ThermostatClient.class);
    private final AlertDispatchService alerts = mock(AlertDispatchService.class);
    private final FamilyRepository families = mock(FamilyRepository.class);
    private final HomeAssistantProperties properties = new HomeAssistantProperties();
    private final TestClock clock = new TestClock();
    private final Family family = new Family();
    private ThermostatMonitor monitor;

    @BeforeEach
    void setUp() {
        properties.setUrl("http://ha.test:8123");
        properties.setToken("ha-token");
        properties.setFamilyUsername("household");
        when(families.findByUsername("household")).thenReturn(Optional.of(family));
        monitor = new ThermostatMonitor(client, properties, families, alerts, clock);
    }

    @Test
    void aNormalHouseIsQuiet() {
        reads(55.0, 85.0);
        monitor.check();
        verifyNoInteractions(alerts);
    }

    @Test
    void aColdRoomIsNamed() {
        reads(60.0, 54.6);
        monitor.check();
        verify(alerts).notifyParents(eq(family), eq(COLD), contains("Bedroom is 55 °F"),
                eq("/?alerts=thermostat"), eq("familyhub-thermostat-cold"));
    }

    @Test
    void aHotHouseIsTold() {
        reads(86.0, null);
        monitor.check();
        verify(alerts).notifyParents(eq(family), eq(HOT), contains("Hall is 86 °F"), any(), any());
    }

    @Test
    void itIsNotRepeatedEveryMinute() {
        reads(50.0, 70.0);
        monitor.check();
        clock.advance(Duration.ofMinutes(1));
        monitor.check();
        // Hovering around the limit is the same cold spell.
        reads(55.5, 70.0);
        monitor.check();
        reads(54.9, 70.0);
        monitor.check();
        verifyTold(COLD, 1);
    }

    @Test
    void itIsRepeatedEverySixHoursWhileItLasts() {
        reads(50.0, 70.0);
        monitor.check();
        clock.advance(Duration.ofHours(6).minusSeconds(1));
        monitor.check();
        verifyTold(COLD, 1);
        clock.advance(Duration.ofSeconds(1));
        monitor.check();
        verifyTold(COLD, 2);
    }

    @Test
    void aNewColdSpellIsToldAgain() {
        reads(50.0, 70.0);
        monitor.check();
        reads(57.0, 70.0);
        monitor.check();
        reads(54.0, 70.0);
        monitor.check();
        verifyTold(COLD, 2);
    }

    @Test
    void offlineIsToldAfterHalfAnHour() {
        when(client.read()).thenThrow(new ResourceAccessException("down"));
        monitor.check();
        clock.advance(Duration.ofMinutes(29));
        monitor.check();
        verifyTold(OFFLINE, 0);
        clock.advance(Duration.ofMinutes(1));
        monitor.check();
        clock.advance(Duration.ofMinutes(1));
        monitor.check();
        verifyTold(OFFLINE, 1);
    }

    @Test
    void aThermostatWithoutAConnectionCountsAsOffline() {
        when(client.read()).thenReturn(Optional.of(reading(false, null, List.of())));
        monitor.check();
        clock.advance(Duration.ofMinutes(30));
        when(client.read()).thenReturn(Optional.empty());
        monitor.check();
        verifyTold(OFFLINE, 1);
    }

    @Test
    void aShortGapStartsTheHalfHourAfresh() {
        when(client.read()).thenReturn(Optional.empty());
        monitor.check();
        clock.advance(Duration.ofMinutes(20));
        reads(70.0, 70.0);
        monitor.check();
        when(client.read()).thenReturn(Optional.empty());
        monitor.check();
        clock.advance(Duration.ofMinutes(20));
        monitor.check();
        verifyTold(OFFLINE, 0);
    }

    @Test
    void nothingIsReadUntilItIsSetUp() {
        properties.setToken("");
        monitor.check();
        verifyNoInteractions(client, alerts);
    }

    @Test
    void anUnknownFamilyIsNobodyToTell() {
        when(families.findByUsername("household")).thenReturn(Optional.empty());
        reads(40.0, 40.0);
        monitor.check();
        verify(alerts, never()).notifyParents(any(), any(), any(), any(), any());
    }

    private void verifyTold(String title, int times) {
        verify(alerts, times(times)).notifyParents(eq(family), eq(title), any(), any(), any());
    }

    private void reads(Double hall, Double bedroom) {
        when(client.read()).thenReturn(Optional.of(
                reading(true, hall, List.of(new ThermostatReading.Room("Bedroom", bedroom)))));
    }

    private static ThermostatReading reading(boolean online, Double hall, List<ThermostatReading.Room> rooms) {
        return new ThermostatReading("climate.hall", "Hall", online, hall, 50, "heat", List.of("heat", "off"),
                "idle", 70.0, null, null, "home", List.of("home"), rooms);
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-15T12:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
