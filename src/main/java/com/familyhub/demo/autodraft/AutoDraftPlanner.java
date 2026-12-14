package com.familyhub.demo.autodraft;

import tools.jackson.databind.JsonNode;

import java.util.Map;

/** Asks a model for a week of dinners, as JSON shaped by a schema. */
public interface AutoDraftPlanner {
    /** True once the planner has an address (and, for Ollama, a model). */
    boolean configured();

    /**
     * One answer, shaped by {@code schema}.
     *
     * @throws com.familyhub.demo.exception.ServiceUnavailableException when the model cannot answer now (503)
     */
    JsonNode plan(String system, String text, Map<String, Object> schema);
}
