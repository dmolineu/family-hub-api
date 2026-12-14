package com.familyhub.demo.autodraft;

import com.familyhub.demo.exception.ServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * The two ways Auto-Draft asks for a week: the Claude gateway (the family's Claude
 * subscription, the default) and a local Ollama model (the fallback setting). A lapsed
 * Claude sign-in must read as "Auto-Draft unavailable", not as a generic error.
 */
class AutoDraftPlannersTest {
    private static final Map<String, Object> SCHEMA = Map.of("type", "object");
    private final ObjectMapper json = JsonMapper.builder().build();

    private ClaudeGatewayPlanner claude(RestClient.Builder builder) {
        AutoDraftProperties properties = new AutoDraftProperties();
        properties.setGatewayUrl("http://claude-gateway:8080/");
        return new ClaudeGatewayPlanner(builder.build(), properties, json);
    }

    @Test
    void claudeSendsTheSystemTextAndSchemaAndReadsTheOutput() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://claude-gateway:8080/v1/structured"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.system").value("Plan dinners"))
                .andExpect(jsonPath("$.content[0].type").value("text"))
                .andExpect(jsonPath("$.content[0].text").value("the week"))
                .andExpect(jsonPath("$.schema.type").value("object"))
                .andExpect(jsonPath("$.model").value("claude-opus-5-5"))
                .andRespond(withSuccess("{\"output\": {\"days\": []}}", MediaType.APPLICATION_JSON));

        JsonNode output = claude(builder).plan("Plan dinners", "the week", SCHEMA);

        assertThat(output.path("days").isArray()).isTrue();
        server.verify();
    }

    @Test
    void aLapsedClaudeSignInSaysAutoDraftIsUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://claude-gateway:8080/v1/structured"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\": \"NOT_SIGNED_IN\", \"message\": \"token refused\"}"));

        assertThatThrownBy(() -> claude(builder).plan("s", "t", SCHEMA))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Auto-Draft unavailable")
                .hasMessageContaining("sign-in");
    }

    @Test
    void aBusyOrLimitedClaudeSaysTryLater() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://claude-gateway:8080/v1/structured"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\": \"BUSY\"}"));

        assertThatThrownBy(() -> claude(builder).plan("s", "t", SCHEMA))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("try again");
    }

    @Test
    void aRefusalIsUnavailableToo() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://claude-gateway:8080/v1/structured"))
                .andRespond(withSuccess("{\"refused\": true}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> claude(builder).plan("s", "t", SCHEMA))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void claudeIsConfiguredOnlyWithAGatewayAddress() {
        AutoDraftProperties properties = new AutoDraftProperties();
        assertThat(new ClaudeGatewayPlanner(RestClient.builder().build(), properties, json).configured()).isFalse();
        properties.setGatewayUrl("http://claude-gateway:8080");
        assertThat(new ClaudeGatewayPlanner(RestClient.builder().build(), properties, json).configured()).isTrue();
    }

    @Test
    void ollamaAsksForJsonShapedByTheSchema() {
        AutoDraftProperties properties = new AutoDraftProperties();
        properties.setOllamaUrl("http://ollama.test:11434");
        properties.setOllamaModel("qwen3:14b");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://ollama.test:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.model").value("qwen3:14b"))
                .andExpect(jsonPath("$.stream").value(false))
                .andExpect(jsonPath("$.format.type").value("object"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[1].content").value("the week"))
                .andRespond(withSuccess("{\"message\": {\"role\": \"assistant\", \"content\": \"{\\\"days\\\": []}\"}}",
                        MediaType.APPLICATION_JSON));

        OllamaPlanner planner = new OllamaPlanner(builder.build(), properties, json);

        assertThat(planner.configured()).isTrue();
        assertThat(planner.plan("Plan dinners", "the week", SCHEMA).path("days").isArray()).isTrue();
    }
}
