package com.familyhub.demo.autodraft;

import com.familyhub.demo.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Asks the Claude gateway (claude-gateway/ in this repository: Claude Code signed in to
 * the family's Claude subscription) for a week of dinners.
 */
@Slf4j
public class ClaudeGatewayPlanner implements AutoDraftPlanner {
    static final String SIGNED_OUT = "Auto-Draft unavailable: the Claude sign-in has lapsed. On the server, run "
            + "claude setup-token and put the token in the stack's .env as CLAUDE_CODE_OAUTH_TOKEN.";

    private final RestClient restClient;
    private final AutoDraftProperties properties;
    private final ObjectMapper json;

    /**
     * @param properties the gateway's address, model and timeouts
     * @param json       writes the request and reads the answer
     */
    public ClaudeGatewayPlanner(AutoDraftProperties properties, ObjectMapper json) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties, json);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    ClaudeGatewayPlanner(RestClient restClient, AutoDraftProperties properties, ObjectMapper json) {
        this.restClient = restClient;
        this.properties = properties;
        this.json = json;
    }

    static JdkClientHttpRequestFactory requestFactory(AutoDraftProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** {@inheritDoc} */
    @Override
    public boolean configured() {
        return properties.getGatewayUrl() != null && !properties.getGatewayUrl().isBlank();
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode plan(String system, String text, Map<String, Object> schema) {
        ObjectNode body = json.createObjectNode();
        body.put("system", system);
        body.set("content", json.createArrayNode().add(json.createObjectNode().put("type", "text").put("text", text)));
        body.set("schema", json.valueToTree(schema));
        body.put("model", properties.getClaudeModel());
        body.put("effort", properties.getClaudeEffort());

        int status;
        String answer;
        try {
            record Reply(int status, String body) {
            }
            Reply reply = restClient.post()
                    .uri(properties.getGatewayUrl().replaceAll("/+$", "") + "/v1/structured")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .exchange((sent, response) -> new Reply(response.getStatusCode().value(),
                            new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
            status = reply.status();
            answer = reply.body();
        } catch (RestClientException e) {
            log.info("Auto-Draft: the Claude gateway could not be reached: {}", e.toString());
            throw new ServiceUnavailableException("Auto-Draft unavailable: the Claude gateway could not be reached.", e);
        }

        JsonNode reply;
        try {
            reply = json.readTree(answer);
        } catch (JacksonException e) {
            reply = json.createObjectNode();
        }
        String error = reply.path("error").asString("");
        if (status == 503 && "NOT_SIGNED_IN".equals(error)) {
            log.warn("Auto-Draft: the Claude gateway is not signed in");
            throw new ServiceUnavailableException(SIGNED_OUT);
        }
        if (status == 429 || status == 503 || status == 504) {
            log.info("Auto-Draft: the Claude gateway answered {} {}", status, error);
            throw new ServiceUnavailableException(
                    "Auto-Draft is busy or at its usage limit; try again in a few minutes.");
        }
        if (status != 200) {
            log.warn("Auto-Draft: the Claude gateway answered {} {}: {}", status, error,
                    reply.path("message").asString(""));
            throw new ServiceUnavailableException("Auto-Draft could not plan the week (gateway answered " + status + ").");
        }
        if (reply.path("refused").asBoolean(false) || !reply.has("output")) {
            throw new ServiceUnavailableException("Auto-Draft unavailable: Claude did not plan this week.");
        }
        return reply.path("output");
    }
}
