package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.ThermostatDtos.ModeRequest;
import com.familyhub.demo.dto.ThermostatDtos.PresetRequest;
import com.familyhub.demo.dto.ThermostatDtos.TargetRequest;
import com.familyhub.demo.dto.ThermostatDtos.ThermostatResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.ParentPinService;
import com.familyhub.demo.thermostat.ThermostatService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The household's thermostat. Every change answers with the thermostat as it is after it. */
@RestController
@RequestMapping("/api/thermostat")
public class ThermostatController {
    private final ThermostatService thermostatService;

    /** @param thermostatService reads and changes the thermostat */
    public ThermostatController(ThermostatService thermostatService) {
        this.thermostatService = thermostatService;
    }

    /** The thermostat now. */
    @GetMapping
    public ResponseEntity<ApiResponse<ThermostatResponse>> view(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(thermostatService.view(family), ""));
    }

    /** A parent sets the target temperature, or both of auto's. */
    @PostMapping("/target")
    public ResponseEntity<ApiResponse<ThermostatResponse>> target(
            @RequestBody(required = false) TargetRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(thermostatService.setTarget(family, request, parentPass), ""));
    }

    /** A parent switches between heat, cool, auto and off. */
    @PostMapping("/mode")
    public ResponseEntity<ApiResponse<ThermostatResponse>> mode(
            @RequestBody(required = false) ModeRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(thermostatService.setMode(family, request, parentPass), ""));
    }

    /** A parent picks home, away or sleep, or goes back to the schedule. */
    @PostMapping("/preset")
    public ResponseEntity<ApiResponse<ThermostatResponse>> preset(
            @RequestBody(required = false) PresetRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(thermostatService.setPreset(family, request, parentPass), ""));
    }
}
