package com.familyhub.demo.thermostat;

import com.familyhub.demo.config.HomeAssistantProperties;
import com.familyhub.demo.dto.ThermostatDtos.ModeRequest;
import com.familyhub.demo.dto.ThermostatDtos.PresetRequest;
import com.familyhub.demo.dto.ThermostatDtos.TargetRequest;
import com.familyhub.demo.dto.ThermostatDtos.ThermostatResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.FamilyEventBus;
import com.familyhub.demo.service.ParentPinService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.function.Consumer;

/**
 * The thermostat on the hub (user, 2026-12-15): anyone in the household sees it; changing
 * it needs a parent (a typed PIN on the wall, nothing on a trusted phone); and the hub
 * only accepts targets from 55 to 72 °F for heating and 70 to 83 °F for cooling. Only the configured family has it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThermostatService {
    private static final String TOPIC = "thermostat";
    private static final String AUTO = "auto";
    private static final String COOL = "cool";
    private static final String OFF = "off";
    private static final String SCHEDULE = "schedule";
    /** The comfort settings the hub offers; a thermostat can have more of its own. */
    private static final List<String> PRESETS = List.of("home", "away", "sleep");
    /** ecobee's usual least distance between auto's two targets. */
    private static final double USUAL_GAP = 5;

    private final ThermostatClient client;
    private final HomeAssistantProperties properties;
    private final ParentPinService parentPinService;
    private final FamilyEventBus eventBus;

    /** The thermostat now; off line rather than an error when it cannot be reached. */
    public ThermostatResponse view(Family family) {
        if (!hasThermostat(family)) {
            return new ThermostatResponse(false, false, null, null, null, null, List.of(), null, null, null, null,
                    null, List.of(), List.of(), properties.getHeatMin(), properties.getHeatMax(),
                properties.getCoolMin(), properties.getCoolMax());
        }
        try {
            return client.read().map(this::response).orElseGet(this::offline);
        } catch (RestClientException e) {
            log.warn("Thermostat not read: {}", e.getMessage());
            return offline();
        }
    }

    /**
     * Sets the target, or both of auto's.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's pass (403)
     * @throws BadRequestException         outside the limits, or not what the mode needs (400)
     * @throws ConflictException           when the thermostat is off (409)
     * @throws ServiceUnavailableException when it is not set up or does not answer (503)
     */
    public ThermostatResponse setTarget(Family family, TargetRequest request, String parentPass) {
        return change(family, parentPass, reading -> {
            if (OFF.equals(reading.mode())) {
                throw new ConflictException("The thermostat is off. Choose heat or cool first.");
            }
            TargetRequest wanted = request == null ? new TargetRequest(null, null, null) : request;
            if (AUTO.equals(reading.mode())) {
                double low = heatTarget(wanted.low());
                double high = coolTarget(wanted.high());
                if (high - low < leastGap(reading)) {
                    throw new BadRequestException("Keep at least " + Math.round(leastGap(reading))
                            + " degrees between the two temperatures.");
                }
                client.setRange(reading.entityId(), low, high);
            } else {
                client.setTarget(reading.entityId(),
                        COOL.equals(reading.mode()) ? coolTarget(wanted.target()) : heatTarget(wanted.target()));
            }
        });
    }

    /**
     * Switches to a mode the thermostat has.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's pass (403)
     * @throws BadRequestException         for a mode it does not have (400)
     * @throws ServiceUnavailableException when it is not set up or does not answer (503)
     */
    public ThermostatResponse setMode(Family family, ModeRequest request, String parentPass) {
        return change(family, parentPass, reading -> {
            if (request == null || request.mode() == null || !reading.modes().contains(request.mode())) {
                throw new BadRequestException("The thermostat doesn't have that mode.");
            }
            client.setMode(reading.entityId(), request.mode());
        });
    }

    /**
     * Holds home, away or sleep, or goes back to the thermostat's schedule.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's pass (403)
     * @throws BadRequestException         for anything else (400)
     * @throws ServiceUnavailableException when it is not set up or does not answer (503)
     */
    public ThermostatResponse setPreset(Family family, PresetRequest request, String parentPass) {
        return change(family, parentPass, reading -> {
            String preset = request == null ? null : request.preset();
            if (SCHEDULE.equals(preset)) {
                client.resumeSchedule(reading.entityId());
            } else if (preset != null && offered(reading).contains(preset)) {
                client.setPreset(reading.entityId(), preset);
            } else {
                throw new BadRequestException("Choose home, away, sleep or the schedule.");
            }
        });
    }

    private ThermostatResponse change(Family family, String parentPass, Consumer<ThermostatReading> step) {
        if (!hasThermostat(family)) {
            throw new ServiceUnavailableException("The thermostat is not set up.");
        }
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        try {
            ThermostatReading reading = client.read().filter(ThermostatReading::online)
                    .orElseThrow(() -> new ServiceUnavailableException("The thermostat is offline."));
            step.accept(reading);
        } catch (RestClientException e) {
            log.warn("Thermostat change failed: {}", e.getMessage());
            throw new ServiceUnavailableException("The thermostat didn't answer. Try again in a minute.", e);
        }
        eventBus.publish(family.getId(), TOPIC);
        return view(family);
    }

    private boolean hasThermostat(Family family) {
        return properties.isEnabled() && properties.getFamilyUsername().equals(family.getUsername());
    }

    private double heatTarget(Double value) {
        return within(value, properties.getHeatMin(), properties.getHeatMax(), "heating");
    }

    private double coolTarget(Double value) {
        return within(value, properties.getCoolMin(), properties.getCoolMax(), "cooling");
    }

    private static double within(Double value, double min, double max, String what) {
        if (value == null || !(value >= min && value <= max)) {
            throw new BadRequestException("Choose a temperature from " + Math.round(min) + " to " + Math.round(max)
                    + " °F for " + what + ".");
        }
        return value;
    }

    /** A thermostat set up for a smaller gap than the usual one keeps the gap it has now. */
    private static double leastGap(ThermostatReading reading) {
        if (reading.targetLow() == null || reading.targetHigh() == null) {
            return USUAL_GAP;
        }
        return Math.min(USUAL_GAP, reading.targetHigh() - reading.targetLow());
    }

    private static List<String> offered(ThermostatReading reading) {
        return PRESETS.stream().filter(reading.presets()::contains).toList();
    }

    private ThermostatResponse response(ThermostatReading r) {
        return new ThermostatResponse(true, r.online(), r.name(), r.temperature(), r.humidity(), r.mode(), r.modes(),
                r.action(), r.target(), r.targetLow(), r.targetHigh(), r.preset(), offered(r), r.rooms(),
                properties.getHeatMin(), properties.getHeatMax(),
                properties.getCoolMin(), properties.getCoolMax());
    }

    private ThermostatResponse offline() {
        return new ThermostatResponse(true, false, null, null, null, null, List.of(), null, null, null, null, null,
                List.of(), List.of(), properties.getHeatMin(), properties.getHeatMax(),
                properties.getCoolMin(), properties.getCoolMax());
    }
}
