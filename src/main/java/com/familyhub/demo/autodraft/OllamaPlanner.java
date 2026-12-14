package com.familyhub.demo.autodraft;

import com.familyhub.demo.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;

/** Asks a local Ollama model for a week of dinners (the fallback to the Claude gateway). */
@Slf4j
public class OllamaPlanner implements AutoDraftPlanner {
    private final RestClient restClient;
    private final AutoDraftProperties properties;
    private final ObjectMapper json;

    /**
     * @param properties Ollama's address, model and timeouts
     * @param json       writes the request and reads the answer
     */
    public OllamaPlanner(AutoDraftProperties properties, ObjectMapper json) {
        this(RestClient.builder().requestFactory(ClaudeGatewayPlanner.requestFactory(properties)).build(),
                properties, json);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    OllamaPlanner(RestClient restClient, AutoDraftProperties properties, ObjectMapper json) {
        this.restClient = restClient;
        this.properties = properties;
        this.json = json;
    }

    /** {@inheritDoc} */
    @Override
    public boolean configured() {
        return properties.getOllamaUrl() != null && !properties.getOllamaUrl().isBlank()
                && properties.getOllamaModel() != null && !properties.getOllamaModel().isBlank();
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode plan(String system, String text, Map<String, Object> schema) {
        ObjectNode body = json.createObjectNode();
        body.put("model", properties.getOllamaModel());
        body.put("stream", false);
        body.set("format", json.valueToTree(schema));
        body.set("messages", json.createArrayNode()
                .add(json.createObjectNode().put("role", "system").put("content", system))
                .add(json.createObjectNode().put("role", "user").put("content", text)));
        try {
            JsonNode reply = restClient.post()
                    .uri(properties.getOllamaUrl().replaceAll("/+$", "") + "/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .retrieve()
                    .body(JsonNode.class);
            return json.readTree(reply == null ? "" : reply.path("message").path("content").asString(""));
        } catch (RestClientException | JacksonException e) {
            log.info("Auto-Draft: Ollama did not answer: {}", e.toString());
            throw new ServiceUnavailableException("Auto-Draft unavailable: the local model did not answer.", e);
        }
    }
}
