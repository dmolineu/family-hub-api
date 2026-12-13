package com.familyhub.demo.controller;

import com.familyhub.demo.dto.AlertsSummaryResponse;
import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.AlertService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Personalized alerts and per-member daily progress rings. */
@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class AlertController {
    private final AlertService alertService;

    @GetMapping
    public ResponseEntity<ApiResponse<AlertsSummaryResponse>> summary(
            @RequestParam(required = false) UUID memberId,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(alertService.summarize(family, memberId), ""));
    }
}
