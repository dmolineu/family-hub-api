package com.familyhub.demo.sports;

import com.familyhub.demo.config.SportsProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Parsing of balldontlie's NBA API, against hand-made fixtures in its shape. */
class BalldontlieProviderTest {
    /** Obviously fake: tests never hold a real key. */
    private static final String KEY = "test-balldontlie-key";

    private MockRestServiceServer server;
    private BalldontlieProvider provider;
    private SportsProperties properties;

    @BeforeEach
    void setUp() {
        properties = new SportsProperties();
        properties.setBalldontlieApiKey(KEY);
        properties.setBalldontlieMinRequestGap(Duration.ZERO);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new BalldontlieProvider(builder.build(), properties,
                Clock.fixed(Instant.parse("2027-01-08T12:00:00Z"), ZoneOffset.UTC));
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("sports/balldontlie/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void coversTheNbaOnlyWithAKey() {
        assertThat(provider.leagues()).containsExactly(SportsLeague.NBA);
        properties.setBalldontlieApiKey("");
        assertThat(provider.leagues()).isEmpty();
    }

    @Test
    void listsTodaysTeamsWithALogoAndLeavesOutDefunctOnes() throws IOException {
        server.expect(once(), requestTo(startsWith("https://api.balldontlie.io/v1/teams")))
                .andExpect(method(HttpMethod.GET))
                // balldontlie takes the bare key, without "Bearer".
                .andExpect(header("Authorization", KEY))
                .andRespond(withSuccess(fixture("teams.json"), MediaType.APPLICATION_JSON));

        List<ProviderTeam> teams = provider.teams(SportsLeague.NBA);
        // A second call within a day is answered from memory.
        provider.teams(SportsLeague.NBA);

        assertThat(teams).containsExactly(
                new ProviderTeam("5", "Chicago Bulls", "Bulls", "CHI",
                        "https://a.espncdn.com/i/teamlogos/nba/500/chi.png"),
                // ESPN spells some abbreviations its own way.
                new ProviderTeam("10", "Golden State Warriors", "Warriors", "GSW",
                        "https://a.espncdn.com/i/teamlogos/nba/500/gs.png"));
        server.verify();
    }

    @Test
    void readsATeamsScheduleAcrossPages() throws IOException {
        server.expect(requestTo(startsWith("https://api.balldontlie.io/v1/games")))
                .andExpect(queryParam("team_ids%5B%5D", "5"))
                .andExpect(queryParam("start_date", "2027-01-01"))
                .andExpect(queryParam("end_date", "2027-01-31"))
                .andRespond(withSuccess(fixture("games-team-page1.json")
                        .replace("\"period\": 3,", "\"period\": 3, \"ist_stage\": \"East Group A\","),
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://api.balldontlie.io/v1/games")))
                .andExpect(queryParam("cursor", "1002"))
                .andRespond(withSuccess(fixture("games-team-page2.json")
                        .replace("\"period\": 2, \"time\": \" \", \"postseason\": false",
                                "\"period\": 2, \"time\": \" \", \"postseason\": true")
                        .replace("\"postponed\": true,", "\"postponed\": true, \"ist_stage\": \"Championship\","),
                        MediaType.APPLICATION_JSON));

        Map<String, ProviderGame> games = provider.schedule(SportsLeague.NBA, "5",
                        LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)).stream()
                .collect(Collectors.toMap(ProviderGame::id, Function.identity()));

        assertThat(games).hasSize(5);
        ProviderGame upcoming = games.get("1001");
        assertThat(upcoming.league()).isEqualTo(SportsLeague.NBA);
        assertThat(upcoming.startAt()).isEqualTo(Instant.parse("2027-01-11T01:00:00Z"));
        assertThat(upcoming.state()).isEqualTo(GameState.SCHEDULED);
        assertThat(upcoming.home()).isEqualTo(new GameSide("5", "Chicago Bulls", "CHI", null));
        assertThat(upcoming.away()).isEqualTo(new GameSide("10", "Golden State Warriors", "GSW", null));
        assertThat(upcoming.detail()).isNull();
        assertThat(upcoming.clock()).isNull();

        ProviderGame live = games.get("1002");
        assertThat(live.state()).isEqualTo(GameState.LIVE);
        assertThat(live.detail()).isEqualTo("Q3");
        assertThat(live.clock()).isEqualTo("3:44");
        assertThat(live.home().score()).isEqualTo(71);
        assertThat(live.away().score()).isEqualTo(68);
        assertThat(live.situation()).containsExactly("Bonus: CHI");

        ProviderGame overtime = games.get("1003");
        assertThat(overtime.state()).isEqualTo(GameState.FINAL);
        assertThat(overtime.detail()).isEqualTo("Final/OT");
        assertThat(overtime.recordSeason()).isEqualTo(2026);
        // Neither a playoff game nor the NBA Cup's final counts; other Cup games do.
        assertThat(games.get("1004").recordSeason()).isNull();
        assertThat(games.get("1005").recordSeason()).isNull();
        assertThat(live.recordSeason()).isEqualTo(2026);
        assertThat(overtime.clock()).isNull();
        assertThat(overtime.situation()).isEmpty();

        ProviderGame halftime = games.get("1004");
        assertThat(halftime.detail()).isEqualTo("Halftime");
        assertThat(halftime.clock()).isNull();

        assertThat(games.get("1005").state()).isEqualTo(GameState.POSTPONED);
        assertThat(games.get("1005").detail()).isEqualTo("Postponed");
        assertThat(games.get("1005").home().score()).isNull();
    }

    @Test
    void refreshesKnownGamesWithOneRequestForTheirDays() throws IOException {
        server.expect(once(), requestTo(startsWith("https://api.balldontlie.io/v1/games")))
                .andExpect(queryParam("start_date", "2027-01-07"))
                .andExpect(queryParam("end_date", "2027-01-09"))
                .andRespond(withSuccess(fixture("games-live.json"), MediaType.APPLICATION_JSON));

        List<ProviderGame> games = provider.games(SportsLeague.NBA, List.of(new ProviderGame("1002",
                SportsLeague.NBA, Instant.parse("2027-01-09T00:30:00Z"), false,
                new GameSide("10", "Golden State Warriors", "GSW", 71),
                new GameSide("5", "Chicago Bulls", "CHI", 68), null, List.of(), GameState.LIVE, "Q3")));

        // Other games that day are not the family's and are left out.
        assertThat(games).singleElement().satisfies(game -> {
            assertThat(game.detail()).isEqualTo("Q4");
            assertThat(game.clock()).isEqualTo("0:58");
            assertThat(game.away().score()).isEqualTo(101);
            assertThat(game.situation()).containsExactly("Bonus: CHI, GSW");
        });
        server.verify();
    }

    @Test
    void asksForNothingWhenNoGamesNeedRefreshingAndHasNoPanel() {
        assertThat(provider.games(SportsLeague.NBA, List.of())).isEmpty();
        assertThat(provider.summary(SportsLeague.NBA, "1002")).isEmpty();
        assertThat(provider.liveScores(SportsLeague.NBA)).isTrue();
        server.verify();
    }
}
