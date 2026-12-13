package com.familyhub.demo.controller;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.FamilyEventBus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Live Server-Sent Events stream for instant wall & phone invalidation. */
@RestController
@RequestMapping("/api/stream")
@RequiredArgsConstructor
public class StreamController {
    private final FamilyEventBus eventBus;

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Family family) {
        return eventBus.subscribe(family.getId());
    }
}
