package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.WallMessageRequest;
import com.familyhub.demo.dto.WallMessageResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.WallMessageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Short messages the wall shows and reads aloud. */
@RestController
@RequestMapping("/api/wall-messages")
@RequiredArgsConstructor
public class WallMessageController {
    private final WallMessageService wallMessageService;

    /** Messages still up, newest first. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<WallMessageResponse>>> active(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(wallMessageService.active(family), ""));
    }

    /** Sends a message to the wall. */
    @PostMapping
    public ResponseEntity<ApiResponse<WallMessageResponse>> send(
            @Valid @RequestBody WallMessageRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(wallMessageService.send(family, request), "Message sent"));
    }

    /** Takes a message off the wall. */
    @PostMapping("/{id}/dismiss")
    public ResponseEntity<Void> dismiss(@PathVariable UUID id, @AuthenticationPrincipal Family family) {
        wallMessageService.dismiss(family, id);
        return ResponseEntity.noContent().build();
    }
}
