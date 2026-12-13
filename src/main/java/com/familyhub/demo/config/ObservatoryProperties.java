package com.familyhub.demo.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Optional Home Lab Observatory (or external dashboard) URL for the PIN-gated launcher. */
@Component
@ConfigurationProperties(prefix = "observatory")
@Getter
@Setter
public class ObservatoryProperties {
    private String webUrl = "";

    public boolean isEnabled() {
        return webUrl != null && webUrl.trim().startsWith("https://");
    }
}
