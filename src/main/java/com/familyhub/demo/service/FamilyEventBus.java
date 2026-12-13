package com.familyhub.demo.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory SSE event bus per family. Connected wall displays and phones receive lightweight
 * invalidation topics ("chores", "approvals", "rewards", "inbox", "calendar", "messages", "games", "alerts")
 * so they refetch only the changed queries within a second.
 */
@Slf4j
@Service
public class FamilyEventBus {
    private static final long EMITTER_TIMEOUT_MS = 30L * 60L * 1000L;

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByFamily = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID familyId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list =
                emittersByFamily.computeIfAbsent(familyId, id -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable remove = () -> {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersByFamily.remove(familyId, list);
            }
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(() -> {
            remove.run();
            emitter.complete();
        });
        emitter.onError(ex -> remove.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("ts", Instant.now().toEpochMilli())));
        } catch (IOException ex) {
            remove.run();
        }
        return emitter;
    }

    /** Notifies every connected screen for this family that the given topic changed. */
    public void publish(UUID familyId, String topic) {
        if (familyId == null || topic == null || topic.isBlank()) {
            return;
        }
        List<SseEmitter> list = emittersByFamily.get(familyId);
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<String, Object> payload = Map.of("topic", topic, "ts", Instant.now().toEpochMilli());
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("invalidate").data(payload));
            } catch (IOException | IllegalStateException ex) {
                list.remove(emitter);
            }
        }
    }

    /** Sends a comment heartbeat every 25s so reverse proxies keep the SSE connection open. */
    @Scheduled(fixedRate = 25_000L)
    public void heartbeat() {
        for (Map.Entry<UUID, CopyOnWriteArrayList<SseEmitter>> entry : emittersByFamily.entrySet()) {
            CopyOnWriteArrayList<SseEmitter> list = entry.getValue();
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException ex) {
                    list.remove(emitter);
                }
            }
            if (list.isEmpty()) {
                emittersByFamily.remove(entry.getKey(), list);
            }
        }
    }

    /** Visible for tests. */
    public int subscriberCount(UUID familyId) {
        List<SseEmitter> list = emittersByFamily.get(familyId);
        return list == null ? 0 : list.size();
    }
}
