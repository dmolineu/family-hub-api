package com.familyhub.demo.plex;

import com.familyhub.demo.config.PlexProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

/**
 * Reading Plex's library with a managed (family) user's token. The shapes are Plex
 * Media Server's JSON (Accept: application/json): sections are "Directory", items are
 * "Metadata", duration is in milliseconds, and genres and collections are {tag} lists.
 */
class HttpPlexClientTest {
    private MockRestServiceServer server;
    private HttpPlexClient client;
    private PlexProperties properties;

    @BeforeEach
    void setUp() {
        properties = new PlexProperties();
        properties.setUrl("https://plex.test:32400");
        properties.setToken("family-token");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpPlexClient(builder.build(), properties);
    }

    @Test
    void readsEveryMovieSectionTheTokenSeesAndSkipsShows() {
        server.expect(requestTo("https://plex.test:32400/library/sections"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Plex-Token", "family-token"))
                .andExpect(header("Accept", "application/json"))
                .andRespond(withSuccess("""
                        {"MediaContainer": {"Directory": [
                          {"key": "1", "type": "movie", "title": "Movies (family)"},
                          {"key": "2", "type": "show", "title": "TV"}]}}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://plex.test:32400/library/sections/1/all")))
                .andExpect(queryParam("type", "1"))
                .andExpect(header("X-Plex-Token", "family-token"))
                .andRespond(withSuccess("""
                        {"MediaContainer": {"Metadata": [
                          {"ratingKey": "101", "title": "Elf", "year": 2003, "duration": 5820000,
                           "contentRating": "PG", "summary": "A human raised by elves.", "viewCount": 2,
                           "thumb": "/library/metadata/101/thumb/1700000000",
                           "Genre": [{"tag": "Comedy"}, {"tag": "Family"}],
                           "Collection": [{"tag": "Christmas"}]},
                          {"ratingKey": "102", "title": "Paddington 2", "year": 2017, "duration": 6240000,
                           "contentRating": "PG"}]}}""", MediaType.APPLICATION_JSON));

        List<PlexMovie> movies = client.movies();

        assertThat(movies).containsExactly(
                new PlexMovie("101", "Elf", 2003, 97, "PG", "A human raised by elves.", true,
                        List.of("Comedy", "Family"), List.of("Christmas"),
                        "/library/metadata/101/thumb/1700000000", "Movies (family)"),
                new PlexMovie("102", "Paddington 2", 2017, 104, "PG", null, false, List.of(), List.of(), null,
                        "Movies (family)"));
        server.verify();
    }

    @Test
    void leavesOutALibraryKeptInASkippedFolder() {
        properties.setSkipFolders(List.of("movies-small"));
        server.expect(requestTo("https://plex.test:32400/library/sections"))
                .andRespond(withSuccess("""
                        {"MediaContainer": {"Directory": [
                          {"key": "1", "type": "movie", "title": "Copies",
                           "Location": [{"id": 1, "path": "/media/movies-small/"}]},
                          {"key": "2", "type": "movie", "title": "Family",
                           "Location": [{"id": 2, "path": "/media/movies-family"}]},
                          {"key": "3", "type": "movie", "title": "movies-small"}]}}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://plex.test:32400/library/sections/2/all")))
                .andRespond(withSuccess("""
                        {"MediaContainer": {"Metadata": [{"ratingKey": "201", "title": "Elf"}]}}""",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://plex.test:32400/library/sections/3/all")))
                .andRespond(withSuccess("""
                        {"MediaContainer": {"Metadata": [{"ratingKey": "301", "title": "Up"}]}}""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.movies()).extracting(PlexMovie::ratingKey).containsExactly("201", "301");
        server.verify();
    }

    @Test
    void postersComeSmallThroughPlexsTranscoder() {
        server.expect(requestTo(startsWith("https://plex.test:32400/photo/:/transcode")))
                .andExpect(queryParam("width", "300"))
                .andExpect(queryParam("url", "%2Flibrary%2Fmetadata%2F101%2Fthumb%2F1700000000"))
                .andExpect(header("X-Plex-Token", "family-token"))
                .andRespond(withSuccess(new byte[]{1, 2, 3}, MediaType.IMAGE_JPEG));

        Optional<PlexImage> poster = client.poster("/library/metadata/101/thumb/1700000000");

        assertThat(poster).isPresent();
        assertThat(poster.get().bytes()).containsExactly(1, 2, 3);
        assertThat(poster.get().contentType()).isEqualTo("image/jpeg");
    }
}
