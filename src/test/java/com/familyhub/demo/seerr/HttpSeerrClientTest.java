package com.familyhub.demo.seerr;

import com.familyhub.demo.config.SeerrProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Seerr's v1 API with the server's key. Search answers TMDB results of every kind
 * (movie, tv, person); mediaInfo.status is Seerr's MediaStatus: 2 pending and 3 processing
 * mean asked for, 4 partly and 5 fully available mean the family has it.
 */
class HttpSeerrClientTest {
    private MockRestServiceServer server;
    private HttpSeerrClient client;

    @BeforeEach
    void setUp() {
        SeerrProperties properties = new SeerrProperties();
        properties.setUrl("http://seerr.test:5055/");
        properties.setApiKey("seerr-key");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpSeerrClient(builder.build(), properties);
    }

    @Test
    void searchKeepsMoviesOnlyWithTheirStatus() {
        // Seerr refuses a query with reserved characters left bare, so every one is encoded.
        server.expect(requestTo(URI.create("http://seerr.test:5055/api/v1/search?query=Elf%27s%20%26%20Co&page=1")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "seerr-key"))
                .andRespond(withSuccess("""
                        {"page": 1, "totalPages": 1, "results": [
                          {"id": 10719, "mediaType": "movie", "title": "Elf", "releaseDate": "2003-10-09",
                           "overview": "A human raised by elves.", "posterPath": "/oOle1.jpg",
                           "mediaInfo": {"status": 5}},
                          {"id": 1, "mediaType": "tv", "name": "Elf Show"},
                          {"id": 2, "mediaType": "person", "name": "Will Ferrell"},
                          {"id": 20, "mediaType": "movie", "title": "Elf Again", "releaseDate": "",
                           "mediaInfo": {"status": 3}},
                          {"id": 30, "mediaType": "movie", "title": "Elf Three", "releaseDate": "2030-01-01",
                           "mediaInfo": {"status": 4}},
                          {"id": 40, "mediaType": "movie", "title": "Elf Four", "releaseDate": "2031-01-01",
                           "mediaInfo": {"status": 2}},
                          {"id": 50, "mediaType": "movie", "title": "Elf Five", "posterPath": null, "mediaInfo": {"status": 1}}]}""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.search("Elf's & Co")).containsExactly(
                new SeerrMovie(10719, "Elf", 2003, "A human raised by elves.", "available", "/oOle1.jpg"),
                new SeerrMovie(20, "Elf Again", null, null, "requested", null),
                new SeerrMovie(30, "Elf Three", 2030, null, "available", null),
                new SeerrMovie(40, "Elf Four", 2031, null, "requested", null),
                new SeerrMovie(50, "Elf Five", null, null, "none", null));
        server.verify();
    }

    @Test
    void posterComesThroughSeerrsOwnImageProxy() {
        server.expect(requestTo("http://seerr.test:5055/imageproxy/tmdb/t/p/w185/oOle1.jpg"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(new byte[]{1, 2, 3}, MediaType.parseMediaType("image/jpg")));

        SeerrImage poster = client.poster("/oOle1.jpg").orElseThrow();
        assertThat(poster.bytes()).containsExactly(1, 2, 3);
        assertThat(poster.contentType()).isEqualTo("image/jpg");
        server.verify();
    }

    @Test
    void anythingButAnImageIsNoPoster() {
        server.expect(requestTo("http://seerr.test:5055/imageproxy/tmdb/t/p/w185/page.jpg"))
                .andRespond(withSuccess("<html>sign in</html>", MediaType.TEXT_HTML));
        server.expect(requestTo("http://seerr.test:5055/imageproxy/tmdb/t/p/w185/empty.jpg"))
                .andRespond(withSuccess(new byte[0], MediaType.IMAGE_JPEG));

        assertThat(client.poster("/page.jpg")).isEmpty();
        assertThat(client.poster("/empty.jpg")).isEmpty();
    }

    @Test
    void requestAsksForTheMovieByItsTmdbId() {
        server.expect(requestTo("http://seerr.test:5055/api/v1/request"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Api-Key", "seerr-key"))
                .andExpect(content().json("{\"mediaType\": \"movie\", \"mediaId\": 10719}", true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\": 7}"));

        client.request(10719);
        server.verify();
    }

    @Test
    void aMovieAlreadyAskedForCountsAsSent() {
        server.expect(requestTo("http://seerr.test:5055/api/v1/request"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\": \"Request for this media already exists.\"}"));

        client.request(10719);
        server.verify();
    }

    @Test
    void aRefusedRequestThrows() {
        server.expect(requestTo("http://seerr.test:5055/api/v1/request"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.request(10719)).isInstanceOf(RestClientException.class);
    }
}
