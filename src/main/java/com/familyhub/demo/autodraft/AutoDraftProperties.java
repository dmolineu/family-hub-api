package com.familyhub.demo.autodraft;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Auto-Draft Week's model. "claude" (the default) asks the Claude gateway, signed in to
 * the family's Claude subscription; "ollama" asks a local Ollama model instead.
 */
@ConfigurationProperties(prefix = "autodraft")
@Configuration
@Data
public class AutoDraftProperties {
    /** claude or ollama. */
    private String provider = "claude";
    /** The Claude gateway, e.g. http://claude-gateway:8080 (the inbox's reader). */
    private String gatewayUrl = "";
    private String claudeModel = "claude-opus-5-5";
    /** A week of dinners is a light task: medium keeps it quick and light on the subscription. */
    private String claudeEffort = "medium";
    /** Ollama's address, e.g. http://192.168.13.6:11434. */
    private String ollamaUrl = "";
    private String ollamaModel = "";
    private Duration connectTimeout = Duration.ofSeconds(3);
    /** Claude Code takes a while to start and think; the gateway itself stops at 4 minutes. */
    private Duration readTimeout = Duration.ofMinutes(4);
}
