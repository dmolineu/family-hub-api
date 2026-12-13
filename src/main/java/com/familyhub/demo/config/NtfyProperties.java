package com.familyhub.demo.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Optional server-default ntfy push configuration (1A/2B). */
@Component
@ConfigurationProperties(prefix = "ntfy")
@Getter
@Setter
public class NtfyProperties {
    /** Default ntfy topic URL used when a member enables ntfy without setting a personal URL. */
    private String url = "";
    /** Optional bearer token for protected ntfy topics/servers. */
    private String token = "";
    /** Public base URL of FamilyHub used for ntfy Click deep links (e.g. https://familyhub.example.com). */
    private String publicUrl = "";
    /** When true, sends only a generic title to ntfy.sh without names or chore details. */
    private boolean privacyMode = false;

    public boolean isDefaultConfigured() {
        return url != null && url.trim().startsWith("https://");
    }
}
