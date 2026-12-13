package com.familyhub.demo.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(2);
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(PROBE_TIMEOUT)
            .build();

    @Autowired(required = false)
    private DataSource dataSource;

    @Value("${inbox.reader-url:}")
    private String claudeGatewayUrl;

    @Value("${mealie.base-url:}")
    private String mealieBaseUrl;

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, String> checks = new LinkedHashMap<>();
        String dbStatus = checkDb();
        checks.put("db", dbStatus);
        checks.put("claudeGateway", checkHttp(claudeGatewayUrl, "/health"));
        checks.put("mealie", checkHttp(mealieBaseUrl, "/api/app/about"));

        boolean dbDown = "DOWN".equals(dbStatus);
        boolean anyDegraded = checks.values().stream().anyMatch("DOWN"::equals);
        String overall = dbDown ? "DOWN" : (anyDegraded ? "DEGRADED" : "UP");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", overall);
        body.put("timestamp", Instant.now().toEpochMilli());
        body.put("service", "family-hub-api");
        body.put("checks", checks);

        return ResponseEntity
                .status(dbDown ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.OK)
                .body(body);
    }

    private String checkDb() {
        if (dataSource == null) {
            return "UNCONFIGURED";
        }
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(2);
            stmt.execute("SELECT 1");
            return "UP";
        } catch (Exception e) {
            return "DOWN";
        }
    }

    private String checkHttp(String baseUrl, String path) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "UNCONFIGURED";
        }
        try {
            String url = baseUrl.replaceAll("/+$", "") + path;
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(PROBE_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<Void> res = HTTP.send(req, HttpResponse.BodyHandlers.discarding());
            return (res.statusCode() >= 200 && res.statusCode() < 400) ? "UP" : "DOWN";
        } catch (Exception e) {
            return "DOWN";
        }
    }
}
