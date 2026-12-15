package com.familyhub.demo.seerr;

import com.familyhub.demo.config.SeerrProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Seerr's v1 API, called with the X-Api-Key header. Search answers TMDB results of every
 * kind; only movies are kept. mediaInfo.status is Seerr's MediaStatus: 2 pending and
 * 3 processing mean asked for, 4 partly and 5 fully available mean the family has it.
 */
@Component
public class HttpSeerrClient implements SeerrClient {
    private static final String API_KEY_HEADER = "X-Api-Key";
    /** Seerr fetches and caches TMDB images here; 185 px wide suits a list row on a 2K wall. */
    private static final String POSTERS = "/imageproxy/tmdb/t/p/w185";
    private final RestClient restClient;
    private final SeerrProperties properties;

    /**
     * Builds the client with short connect and read timeouts.
     *
     * @param properties where Seerr is and its API key
     */
    @Autowired
    public HttpSeerrClient(SeerrProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    HttpSeerrClient(RestClient restClient, SeerrProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    private static ClientHttpRequestFactory requestFactory(SeerrProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** {@inheritDoc} */
    @Override
    public List<SeerrMovie> search(String query) {
        // A URI variable is encoded strictly (' & and spaces too); Seerr refuses a bare one.
        JsonNode body = restClient.get()
                .uri(base() + "/api/v1/search?query={query}&page=1", query)
                .header(API_KEY_HEADER, properties.getApiKey())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);
        List<SeerrMovie> movies = new ArrayList<>();
        if (body == null) {
            return movies;
        }
        for (JsonNode item : body.path("results")) {
            if (!"movie".equals(item.path("mediaType").asString())) {
                continue;
            }
            movies.add(new SeerrMovie(
                    item.path("id").asInt(),
                    item.path("title").asString(),
                    year(item.path("releaseDate").asString("")),
                    text(item.path("overview")),
                    status(item.path("mediaInfo").path("status").asInt(0)),
                    text(item.path("posterPath"))));
        }
        return movies;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<SeerrImage> poster(String posterPath) {
        ResponseEntity<byte[]> response = restClient.get()
                .uri(base() + POSTERS + posterPath)
                .retrieve()
                .toEntity(byte[].class);
        byte[] body = response.getBody();
        MediaType type = response.getHeaders().getContentType();
        if (body == null || body.length == 0 || type == null || !"image".equals(type.getType())) {
            return Optional.empty();
        }
        return Optional.of(new SeerrImage(body, type.toString()));
    }

    /** {@inheritDoc} */
    @Override
    public void request(int tmdbId) {
        restClient.post()
                .uri(base() + "/api/v1/request")
                .header(API_KEY_HEADER, properties.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mediaType", "movie", "mediaId", tmdbId))
                .retrieve()
                // 409: Seerr has a request for it already, which is what was wanted.
                .onStatus(status -> status.value() == HttpStatus.CONFLICT.value(), (request, response) -> { })
                .toBodilessEntity();
    }

    private String base() {
        String url = properties.getUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static Integer year(String releaseDate) {
        return releaseDate.matches("\\d{4}-.*") ? Integer.valueOf(releaseDate.substring(0, 4)) : null;
    }

    private static String status(int mediaStatus) {
        return switch (mediaStatus) {
            case 4, 5 -> "available";
            case 2, 3 -> "requested";
            default -> "none";
        };
    }

    private static String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() || node.asString().isBlank() ? null : node.asString();
    }
}
