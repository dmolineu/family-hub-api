package com.familyhub.demo.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * The family's Seerr (movie request) server, for Movie Night's "ask for a movie". The API
 * key stays on this server. Asking is off until both {@code url} and {@code apiKey} are set.
 */
@ConfigurationProperties(prefix = "seerr")
@Configuration
@Data
public class SeerrProperties {
    /** Where this server reaches Seerr, e.g. http://192.168.1.2:5055. */
    private String url = "";
    /** Seerr's API key (Settings → General). Requests made with it count as Seerr's admin's. */
    private String apiKey = "";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(10);

    /** True once both the address and the key are set. */
    public boolean isEnabled() {
        return url != null && !url.isBlank() && apiKey != null && !apiKey.isBlank();
    }
}
