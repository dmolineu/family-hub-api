package com.familyhub.demo.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

/**
 * The family's Plex server, for Movie Night. The token must be a managed (family) user's,
 * never the owner's: Plex then shows only the libraries shared with that user, so grown-up
 * libraries never reach the wall. It stays on this server; browsers fetch posters through
 * it. Movie Night is off until both {@code url} and {@code token} are set.
 */
@ConfigurationProperties(prefix = "plex")
@Configuration
@Data
public class PlexProperties {
    /** Where this server reaches Plex, e.g. https://192-168-1-2.<id>.plex.direct:32400 (Plex refuses cleartext from other hosts). */
    private String url = "";
    /** A managed (family) user's Plex token. */
    private String token = "";
    /**
     * Movie libraries left out, by the name of the folder they are in: for one that only holds
     * smaller copies of movies in the other libraries. A folder, because a title can be changed in Plex.
     */
    private List<String> skipFolders = List.of();
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(15);

    /** True once both the address and the token are set. */
    public boolean isEnabled() {
        return url != null && !url.isBlank() && token != null && !token.isBlank();
    }
}
