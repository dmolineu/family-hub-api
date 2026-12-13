package com.familyhub.demo.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Sends push notifications via HTTP POST to an HTTPS ntfy topic URL. */
@Slf4j
@Component
public class HttpNtfySender implements NtfySender {
    private static final Duration TIMEOUT = Duration.ofSeconds(6);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .build();

    @Override
    public boolean send(String topicUrl, String title, String body, String clickUrl, String tags, String bearerToken) {
        if (topicUrl == null || !topicUrl.trim().startsWith("https://")) {
            return false;
        }
        try {
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(URI.create(topicUrl.trim()))
                    .timeout(TIMEOUT)
                    .header("Title", sanitizeHeader(title == null ? "FamilyHub" : title))
                    .header("Tags", sanitizeHeader(tags == null || tags.isBlank() ? "bell" : tags))
                    .header("Priority", "default")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            body == null ? "" : body, StandardCharsets.UTF_8));
            if (clickUrl != null && clickUrl.startsWith("https://")) {
                req.header("Click", sanitizeHeader(clickUrl));
            }
            if (bearerToken != null && !bearerToken.isBlank()) {
                req.header("Authorization", "Bearer " + sanitizeHeader(bearerToken));
            }
            HttpResponse<Void> res = httpClient.send(req.build(), HttpResponse.BodyHandlers.discarding());
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                return true;
            }
            log.warn("ntfy push returned HTTP {}", res.statusCode());
            return false;
        } catch (Exception ex) {
            log.warn("ntfy push failed: {}", ex.getMessage());
            return false;
        }
    }

    private static String sanitizeHeader(String value) {
        return value.replace('\r', ' ').replace('\n', ' ').trim();
    }
}
