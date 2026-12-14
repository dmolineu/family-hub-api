package com.familyhub.demo.autodraft;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/** Picks Auto-Draft's model from {@code autodraft.provider}: claude (default) or ollama. */
@Configuration
public class AutoDraftConfig {
    /**
     * The planner the setting names.
     *
     * @param properties the provider and its address
     * @param json       the application's JSON mapper
     * @return the Claude gateway planner, or the Ollama one for provider "ollama"
     */
    @Bean
    public AutoDraftPlanner autoDraftPlanner(AutoDraftProperties properties, ObjectMapper json) {
        if ("ollama".equalsIgnoreCase(properties.getProvider())) {
            return new OllamaPlanner(properties, json);
        }
        return new ClaudeGatewayPlanner(properties, json);
    }
}
