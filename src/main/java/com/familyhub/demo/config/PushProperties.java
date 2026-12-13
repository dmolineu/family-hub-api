package com.familyhub.demo.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** VAPID configuration for outbound Web Push notifications. Off until both keys are set. */
@Component
@ConfigurationProperties(prefix = "push")
@Getter
@Setter
public class PushProperties {
    private String vapidPublicKey = "";
    private String vapidPrivateKey = "";
    private String subject = "mailto:familyhub@example.com";

    public boolean isConfigured() {
        return vapidPublicKey != null && !vapidPublicKey.isBlank()
                && vapidPrivateKey != null && !vapidPrivateKey.isBlank();
    }
}
