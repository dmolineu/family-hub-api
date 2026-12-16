package com.familyhub.demo.thermostat;

import java.util.List;

/**
 * What the thermostat says now, in °F. Values it does not give are null: an offline
 * thermostat has only its id and name.
 *
 * @param entityId    its id in Home Assistant
 * @param name        its name
 * @param online      false when it has lost its connection
 * @param temperature the temperature it steers by
 * @param humidity    percent
 * @param mode        heat, cool, auto or off
 * @param modes       the modes this equipment has
 * @param action      heating, cooling, drying, fan or idle
 * @param target      the target when heating or cooling
 * @param targetLow   auto: heat below this
 * @param targetHigh  auto: cool above this
 * @param preset      the comfort setting in force, or "temp" for a temperature set by hand
 * @param presets     the comfort settings it has
 * @param rooms       the room sensors, by name
 */
public record ThermostatReading(String entityId, String name, boolean online, Double temperature, Integer humidity,
                                String mode, List<String> modes, String action, Double target, Double targetLow,
                                Double targetHigh, String preset, List<String> presets, List<Room> rooms) {
    /**
     * A room sensor.
     *
     * @param name        the room
     * @param temperature its temperature, null when the sensor gives none
     */
    public record Room(String name, Double temperature) {}
}
