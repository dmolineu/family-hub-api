package com.familyhub.demo.plex;

import com.familyhub.demo.config.PlexProperties;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.Optional;

/**
 * Plex Media Server's library API, read with the managed user's token in the
 * X-Plex-Token header (not the query string, so it stays out of access logs).
 */
@Component
public class HttpPlexClient implements PlexClient {
    /** Poster size asked of Plex's transcoder: big enough for a wall tile, small to send. */
    static final int POSTER_WIDTH = 300;
    static final int POSTER_HEIGHT = 450;

    private final RestClient restClient;
    private final PlexProperties properties;

    /**
     * Builds the client with short connect and read timeouts.
     *
     * @param properties where Plex is and the token to use
     */
    @Autowired
    public HttpPlexClient(PlexProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)).build(), properties);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    HttpPlexClient(RestClient restClient, PlexProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    private static ClientHttpRequestFactory requestFactory(PlexProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.getReadTimeout());
        return factory;
    }

    /** {@inheritDoc} */
    @Override
    public List<PlexMovie> movies() {
        JsonNode sections = get("/library/sections");
        List<PlexMovie> movies = new ArrayList<>();
        for (JsonNode section : sections.path("MediaContainer").path("Directory")) {
            if (!"movie".equals(section.path("type").asString()) || isSkipped(section)) {
                continue;
            }
            JsonNode items = get("/library/sections/" + section.path("key").asString() + "/all?type=1");
            for (JsonNode item : items.path("MediaContainer").path("Metadata")) {
                movies.add(new PlexMovie(
                        item.path("ratingKey").asString(),
                        item.path("title").asString(),
                        item.has("year") ? item.path("year").asInt() : null,
                        (int) (item.path("duration").asLong(0) / 60_000),
                        text(item.path("contentRating")),
                        text(item.path("summary")),
                        item.path("viewCount").asInt(0) > 0,
                        tags(item.path("Genre")),
                        tags(item.path("Collection")),
                        text(item.path("thumb")),
                        text(section.path("title"))));
            }
        }
        return movies;
    }

    /** Whether the library is in one of the folders the settings leave out. */
    private boolean isSkipped(JsonNode section) {
        for (JsonNode location : section.path("Location")) {
            String[] folders = location.path("path").asString().split("[/\\\\]+");
            if (folders.length > 0 && properties.getSkipFolders().contains(folders[folders.length - 1])) {
                return true;
            }
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<PlexImage> poster(String thumbPath) {
        ResponseEntity<byte[]> response = restClient.get()
                .uri(properties.getUrl() + "/photo/:/transcode?width={w}&height={h}&minSize=1&url={u}",
                        POSTER_WIDTH, POSTER_HEIGHT, thumbPath)
                .header("X-Plex-Token", properties.getToken())
                .retrieve()
                .toEntity(byte[].class);
        byte[] body = response.getBody();
        if (body == null || body.length == 0) {
            return Optional.empty();
        }
        MediaType type = response.getHeaders().getContentType();
        return Optional.of(new PlexImage(body, type == null ? MediaType.IMAGE_JPEG_VALUE : type.toString()));
    }

    private JsonNode get(String path) {
        return restClient.get()
                .uri(properties.getUrl() + path)
                .header("X-Plex-Token", properties.getToken())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);
    }

    private static String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() || node.asString().isBlank() ? null : node.asString();
    }

    private static List<String> tags(JsonNode list) {
        List<String> tags = new ArrayList<>();
        for (JsonNode tag : list) {
            tags.add(tag.path("tag").asString());
        }
        return tags;
    }
}
