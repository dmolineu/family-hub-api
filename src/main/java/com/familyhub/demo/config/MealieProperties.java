package com.familyhub.demo.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * The family's Mealie recipe box (a separate app on the same server). FamilyHub reads it
 * with one API token kept here, on the server only: phones and the wall never hold it.
 * Mealie is off until all three of {@code base-url}, {@code web-url} and {@code api-token}
 * are set.
 */
@ConfigurationProperties(prefix = "mealie")
@Configuration
@Data
public class MealieProperties {
    /** Where this server reaches Mealie's API, e.g. http://192.168.13.6:9925. */
    private String baseUrl = "";
    /** Where a browser opens Mealie, e.g. https://recipes.example.com. */
    private String webUrl = "";
    /** A Mealie API token (the "wall" user: no admin or manage rights). */
    private String apiToken = "";
    /** Mealie's group in recipe page addresses (/g/{group}/r/{slug}); "home" unless renamed. */
    private String groupSlug = "home";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(8);
}
