package com.familyhub.demo.integration;

import com.familyhub.demo.thermostat.ThermostatClient;
import com.familyhub.demo.thermostat.ThermostatReading;
import org.springframework.web.client.ResourceAccessException;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/** A thermostat that keeps what it is told, and can be off line; a test resets it first. */
class FakeThermostatClient implements ThermostatClient {
    /** Every change it was sent, in words such as "target 70.0". */
    final List<String> sent = new CopyOnWriteArrayList<>();
    volatile boolean down;
    volatile boolean online;
    volatile String mode;
    volatile Double target;
    volatile Double low;
    volatile Double high;

    FakeThermostatClient() {
        reset();
    }

    void reset() {
        sent.clear();
        down = false;
        online = true;
        mode = "heat";
        target = 71.0;
        low = null;
        high = null;
    }

    @Override
    public Optional<ThermostatReading> read() {
        failWhenDown();
        return Optional.of(new ThermostatReading("climate.hall", "Hall Thermostat", online, 69.4, 55, mode,
                List.of("auto", "heat", "cool", "off"), "heating", target, low, high, "temp",
                List.of("Home Peak", "away", "home", "sleep", "away_indefinitely"),
                List.of(new ThermostatReading.Room("Bedroom", 72.1))));
    }

    @Override
    public void setTarget(String entityId, double newTarget) {
        record("target " + newTarget);
        target = newTarget;
    }

    @Override
    public void setRange(String entityId, double newLow, double newHigh) {
        record("range " + newLow + " " + newHigh);
        low = newLow;
        high = newHigh;
    }

    @Override
    public void setMode(String entityId, String newMode) {
        record("mode " + newMode);
        mode = newMode;
    }

    @Override
    public void setPreset(String entityId, String preset) {
        record("preset " + preset);
    }

    @Override
    public void resumeSchedule(String entityId) {
        record("schedule");
    }

    private void record(String change) {
        failWhenDown();
        sent.add(change);
    }

    private void failWhenDown() {
        if (down) {
            throw new ResourceAccessException("Home Assistant is down");
        }
    }
}
