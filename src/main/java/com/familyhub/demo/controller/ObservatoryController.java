package com.familyhub.demo.controller;

import com.familyhub.demo.config.ObservatoryProperties;
import com.familyhub.demo.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes whether the PIN-protected Home Lab Observatory launcher is configured. */
@RestController
@RequestMapping("/api/observatory")
@RequiredArgsConstructor
public class ObservatoryController {
    private final ObservatoryProperties properties;

    public record ObservatoryConfigResponse(boolean enabled, String webUrl) {}

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<ObservatoryConfigResponse>> config() {
        return ResponseEntity.ok(new ApiResponse<>(
                new ObservatoryConfigResponse(
                        properties.isEnabled(),
                        properties.isEnabled() ? properties.getWebUrl().trim() : ""
                ),
                ""
        ));
    }
}
