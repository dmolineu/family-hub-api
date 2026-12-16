package com.familyhub.demo.dto;

import com.familyhub.demo.thermostat.ThermostatReading;

import java.util.List;

/** What the thermostat screens send and get. All temperatures are in °F. */
public final class ThermostatDtos {
    private ThermostatDtos() {}

    /**
     * The thermostat now. Off line, only {@code enabled}, {@code online} and the limits mean
     * anything; for a family without one, only {@code enabled} does.
     */
    public record ThermostatResponse(boolean enabled, boolean online, String name, Double temperature,
                                     Integer humidity, String mode, List<String> modes, String action,
                                     Double target, Double targetLow, Double targetHigh, String preset,
                                     List<String> presets, List<ThermostatReading.Room> rooms,
                                     double heatMin, double heatMax, double coolMin, double coolMax) {}

    /** {@code target} when heating or cooling; {@code low} and {@code high} in auto. */
    public record TargetRequest(Double target, Double low, Double high) {}

    /** heat, cool, auto or off. */
    public record ModeRequest(String mode) {}

    /** home, away, sleep, or schedule to end every hold. */
    public record PresetRequest(String preset) {}
}
