package com.familyhub.demo.thermostat;

import java.util.Optional;

/**
 * The house's thermostat. Every method throws a
 * {@link org.springframework.web.client.RestClientException} when it cannot be reached or
 * refuses.
 */
public interface ThermostatClient {
    /** The thermostat's state now; empty when there is none. */
    Optional<ThermostatReading> read();

    /** Sets the one target heating or cooling steers by. */
    void setTarget(String entityId, double target);

    /** Sets both targets of auto: heat below {@code low}, cool above {@code high}. */
    void setRange(String entityId, double low, double high);

    /** Switches to heat, cool, auto or off. */
    void setMode(String entityId, String mode);

    /** Holds a comfort setting such as home, away or sleep. */
    void setPreset(String entityId, String preset);

    /** Ends every hold, so the thermostat's own schedule steers again. */
    void resumeSchedule(String entityId);
}
