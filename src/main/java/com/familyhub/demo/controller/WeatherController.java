package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.WeatherDetailResponse;
import com.familyhub.demo.dto.WeatherPlaceRequest;
import com.familyhub.demo.dto.WeatherPlaceResponse;
import com.familyhub.demo.dto.WeatherResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.WeatherPlaceService;
import com.familyhub.demo.service.WeatherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The Home card's forecast, and the Weather screen with its saved places. */
@RestController
@RequestMapping("/api/weather")
@RequiredArgsConstructor
public class WeatherController {
    private final WeatherService weatherService;
    private final WeatherPlaceService weatherPlaceService;

    /** 204 until the family sets a weather location in settings. */
    @GetMapping
    public ResponseEntity<ApiResponse<WeatherResponse>> currentWeather(@AuthenticationPrincipal Family family) {
        return weatherService.currentWeather(family)
                .map(weather -> ResponseEntity.ok(new ApiResponse<>(weather, "")))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * The Weather screen for one place: the default without {@code place}, else that
     * saved place. 204 when the default is asked for and none is set.
     */
    @GetMapping("/detail")
    public ResponseEntity<ApiResponse<WeatherDetailResponse>> detail(@AuthenticationPrincipal Family family,
                                                                     @RequestParam(required = false) UUID place) {
        return weatherPlaceService.point(family, place)
                .map(point -> ResponseEntity.ok(new ApiResponse<>(weatherService.detail(point), "")))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** The places on the Weather screen, the default first. */
    @GetMapping("/places")
    public ResponseEntity<ApiResponse<List<WeatherPlaceResponse>>> places(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(weatherPlaceService.list(family), ""));
    }

    /** Adds a place to track; needs a parent's PIN. */
    @PostMapping("/places")
    public ResponseEntity<ApiResponse<WeatherPlaceResponse>> addPlace(@AuthenticationPrincipal Family family,
                                                                      @RequestBody @Valid WeatherPlaceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(weatherPlaceService.add(family, request), "Place added"));
    }

    /** Stops tracking a saved place; needs a parent's PIN, sent in the body. */
    @DeleteMapping("/places/{id}")
    public ResponseEntity<Void> removePlace(@AuthenticationPrincipal Family family,
                                            @PathVariable UUID id,
                                            @RequestBody @Valid ParentPinRequest request) {
        weatherPlaceService.remove(family, id, request);
        return ResponseEntity.noContent().build();
    }

    /** Makes a saved place the default (the old default stays saved); needs a parent's PIN. */
    @PostMapping("/places/{id}/default")
    public ResponseEntity<ApiResponse<List<WeatherPlaceResponse>>> makeDefault(@AuthenticationPrincipal Family family,
                                                                               @PathVariable UUID id,
                                                                               @RequestBody @Valid ParentPinRequest request) {
        return ResponseEntity.ok(new ApiResponse<>(weatherPlaceService.makeDefault(family, id, request), "Default changed"));
    }
}
