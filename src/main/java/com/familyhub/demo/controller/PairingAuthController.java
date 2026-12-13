package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.service.DeviceTokenService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Public TV-style wall pairing endpoints (under /api/auth/** so unauthenticated displays can pair). */
@RestController
@RequestMapping("/api/auth/pair")
@RequiredArgsConstructor
public class PairingAuthController {
    private final DeviceTokenService deviceTokenService;

    public record StartRequest(String deviceName, String deviceType) {}

    public record PollRequest(@NotNull UUID pairingId, @NotBlank String code) {}

    @PostMapping("/start")
    public ResponseEntity<ApiResponse<DeviceTokenService.PairingStartResponse>> start(
            @RequestBody(required = false) StartRequest request
    ) {
        String name = request == null ? null : request.deviceName();
        String type = request == null ? null : request.deviceType();
        return ResponseEntity.ok(new ApiResponse<>(deviceTokenService.startPairing(name, type), ""));
    }

    @PostMapping("/poll")
    public ResponseEntity<ApiResponse<DeviceTokenService.PairingPollResponse>> poll(
            @Valid @RequestBody PollRequest request
    ) {
        return ResponseEntity.ok(new ApiResponse<>(
                deviceTokenService.pollPairing(request.pairingId(), request.code()),
                ""
        ));
    }
}
