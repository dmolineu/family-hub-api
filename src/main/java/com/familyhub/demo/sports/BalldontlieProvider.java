package com.familyhub.demo.sports;

import com.familyhub.demo.config.SportsProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The NBA from balldontlie ({@code api.balldontlie.io}). Its free plan has teams and
 * games, and its games are updated while they are played, with the period, the game
 * clock and who is in the bonus; box scores need a paid plan, so there is no panel. Its
 * terms allow showing the data in a personal app. The free plan allows 5 requests a
 * minute, so requests are spaced out ({@code sports.balldontlie-min-request-gap}) and
 * live games are refreshed with one request for their days. Off without a key.
 */
@Component
public class BalldontlieProvider implements SportsDataProvider {
    private static final int PAGE_SIZE = 100;
    /** A team's season is at most a page or two; more pages mean something is wrong. */
    private static final int MAX_PAGES = 5;
    private static final int REGULATION_PERIODS = 4;
    /** balldontlie dates games by their day in US Eastern time. */
    private static final ZoneId NBA_DAY_ZONE = ZoneId.of("America/New_York");
    /** Where ESPN's logo CDN spells an abbreviation differently from balldontlie. */
    private static final Map<String, String> ESPN_ABBREVIATIONS = Map.of(
            "GSW", "gs", "NOP", "no", "NYK", "ny", "SAS", "sa", "UTA", "utah", "WAS", "wsh");

    private final RestClient restClient;
    private final SportsProperties properties;
    private final Clock clock;
    private Teams teams;
    private Instant lastRequestAt = Instant.EPOCH;

    private record Teams(List<ProviderTeam> list, Instant readAt) {}

    /** Builds the provider with the shared sports HTTP client. */
    @Autowired
    public BalldontlieProvider(SportsProperties properties, Clock clock) {
        this(SportsHttp.client(properties), properties, clock);
    }

    /** Test seam: a fully built client (for example bound to a MockRestServiceServer). */
    BalldontlieProvider(RestClient restClient, SportsProperties properties, Clock clock) {
        this.restClient = restClient;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public Set<SportsLeague> leagues() {
        return properties.getBalldontlieApiKey().isBlank() ? Set.of() : Set.of(SportsLeague.NBA);
    }

    /** Today's 30 teams; balldontlie also lists defunct ones, which have no conference. */
    @Override
    public synchronized List<ProviderTeam> teams(SportsLeague league) {
        Instant now = Instant.now(clock);
        if (teams == null || teams.readAt().plus(properties.getTeamListTtl()).isBefore(now)) {
            List<ProviderTeam> list = new ArrayList<>();
            for (JsonNode team : get("/v1/teams", Map.of()).path("data")) {
                if (team.path("conference").asText("").isBlank()) {
                    continue;
                }
                String abbreviation = team.path("abbreviation").asText();
                list.add(new ProviderTeam(team.path("id").asText(), team.path("full_name").asText(),
                        team.path("name").asText(), abbreviation, logoUrl(abbreviation)));
            }
            teams = new Teams(List.copyOf(list), now);
        }
        return teams.list();
    }

    @Override
    public List<ProviderGame> schedule(SportsLeague league, String teamId, LocalDate from, LocalDate to) {
        return pages(Map.of("team_ids[]", teamId, "start_date", from.toString(), "end_date", to.toString()));
    }

    /**
     * One request covering every day the known games fall on (a day either side, since
     * balldontlie dates games in Eastern time), keeping only the known games.
     */
    @Override
    public List<ProviderGame> games(SportsLeague league, Collection<ProviderGame> known) {
        if (known.isEmpty()) {
            return List.of();
        }
        Set<String> ids = known.stream().map(ProviderGame::id).collect(Collectors.toSet());
        LocalDate first = known.stream().map(g -> LocalDate.ofInstant(g.startAt(), NBA_DAY_ZONE))
                .min(LocalDate::compareTo).orElseThrow().minusDays(1);
        LocalDate last = known.stream().map(g -> LocalDate.ofInstant(g.startAt(), NBA_DAY_ZONE))
                .max(LocalDate::compareTo).orElseThrow().plusDays(1);
        return pages(Map.of("start_date", first.toString(), "end_date", last.toString())).stream()
                .filter(game -> ids.contains(game.id()))
                .toList();
    }

    /** Box scores need a paid plan, so the NBA has no details panel. */
    @Override
    public Optional<GameSummary> summary(SportsLeague league, String gameId) {
        return Optional.empty();
    }

    /** The free plan allows 5 requests a minute; live games are asked about no more than twice a minute. */
    @Override
    public Duration liveRefreshInterval(SportsLeague league) {
        return Duration.ofSeconds(30);
    }

    // ----------------------------------------------------------------- parsing

    private List<ProviderGame> pages(Map<String, String> query) {
        List<ProviderGame> games = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            Map<String, String> params = new LinkedHashMap<>(query);
            params.put("per_page", String.valueOf(PAGE_SIZE));
            if (cursor != null) {
                params.put("cursor", cursor);
            }
            JsonNode body = get("/v1/games", params);
            for (JsonNode game : body.path("data")) {
                games.add(game(game));
            }
            JsonNode next = body.path("meta").path("next_cursor");
            if (next.isMissingNode() || next.isNull()) {
                return games;
            }
            cursor = next.asText();
        }
        throw new IllegalStateException("balldontlie returned more than " + MAX_PAGES + " pages for " + query);
    }

    private ProviderGame game(JsonNode game) {
        GameState state = state(game);
        boolean scored = state == GameState.LIVE || state == GameState.FINAL || state == GameState.SUSPENDED;
        int period = game.path("period").asInt(0);
        boolean halftime = "Halftime".equalsIgnoreCase(game.path("status").asText(""));
        GameSide home = side(game.path("home_team"), scored ? game.path("home_team_score").asInt() : null);
        GameSide away = side(game.path("visitor_team"), scored ? game.path("visitor_team_score").asInt() : null);
        String time = game.path("time").asText("").trim();
        String clockText = state == GameState.LIVE && !halftime && !time.isEmpty() ? time : null;
        List<String> situation = new ArrayList<>();
        if (state == GameState.LIVE) {
            List<String> inBonus = new ArrayList<>();
            if (game.path("visitor_in_bonus").asBoolean(false)) {
                inBonus.add(away.abbreviation());
            }
            if (game.path("home_in_bonus").asBoolean(false)) {
                inBonus.add(home.abbreviation());
            }
            if (!inBonus.isEmpty()) {
                situation.add("Bonus: " + String.join(", ", inBonus));
            }
        }
        boolean hasTime = game.hasNonNull("datetime");
        Instant startAt = hasTime
                ? Instant.parse(game.path("datetime").asText())
                : LocalDate.parse(game.path("date").asText()).atStartOfDay(NBA_DAY_ZONE).toInstant();
        return new ProviderGame(
                game.path("id").asText(),
                SportsLeague.NBA,
                startAt,
                !hasTime,
                home,
                away,
                null,
                List.of(),
                state,
                detail(state, period, halftime),
                clockText,
                situation,
                recordSeason(game));
    }

    /**
     * A team's record is its regular season: not the playoffs, and not the NBA Cup's final,
     * the one Cup game the league leaves out of the standings.
     */
    private static Integer recordSeason(JsonNode game) {
        boolean counts = !game.path("postseason").asBoolean(false)
                && !"Championship".equalsIgnoreCase(game.path("ist_stage").asText(""));
        return counts && game.path("season").isNumber() ? game.path("season").asInt() : null;
    }

    /** {@code status_state} first; older games without it fall back to the status text. */
    private static GameState state(JsonNode game) {
        String coded = game.path("status_state").asText("");
        int period = game.path("period").asInt(0);
        return switch (coded) {
            case "scheduled" -> GameState.SCHEDULED;
            case "in_progress" -> GameState.LIVE;
            case "final" -> GameState.FINAL;
            case "postponed" -> GameState.POSTPONED;
            case "canceled", "abandoned" -> GameState.CANCELLED;
            case "suspended" -> GameState.SUSPENDED;
            case "delayed" -> period > 0 ? GameState.LIVE : GameState.SCHEDULED;
            default -> {
                String status = game.path("status").asText("");
                if (game.path("postponed").asBoolean(false)) {
                    yield GameState.POSTPONED;
                }
                if (status.startsWith("Final")) {
                    yield GameState.FINAL;
                }
                yield period > 0 ? GameState.LIVE : GameState.SCHEDULED;
            }
        };
    }

    /** "Q3", "Halftime", "OT", "2OT", "Final", "Final/OT", "Postponed"; null before a game. */
    private static String detail(GameState state, int period, boolean halftime) {
        return switch (state) {
            case LIVE -> halftime ? "Halftime" : periodName(period);
            case FINAL -> period > REGULATION_PERIODS ? "Final/" + periodName(period) : "Final";
            case POSTPONED -> "Postponed";
            case CANCELLED -> "Cancelled";
            case SUSPENDED -> "Suspended";
            case SCHEDULED -> null;
        };
    }

    private static String periodName(int period) {
        if (period <= 0) {
            return null;
        }
        if (period <= REGULATION_PERIODS) {
            return "Q" + period;
        }
        int overtime = period - REGULATION_PERIODS;
        return overtime == 1 ? "OT" : overtime + "OT";
    }

    private static GameSide side(JsonNode team, Integer score) {
        return new GameSide(team.path("id").asText(), team.path("full_name").asText(),
                team.path("abbreviation").asText(null), score);
    }

    private String logoUrl(String abbreviation) {
        String espn = ESPN_ABBREVIATIONS.getOrDefault(abbreviation, abbreviation.toLowerCase(Locale.ROOT));
        return properties.getNbaLogoUrl().replace("{abbr}", espn);
    }

    // ----------------------------------------------------------------- helpers

    /**
     * One GET, spaced at least {@code sports.balldontlie-min-request-gap} after the last.
     * Synchronized so the daily sync and the live poller never send two at once.
     */
    private synchronized JsonNode get(String path, Map<String, String> params) {
        Duration gap = properties.getBalldontlieMinRequestGap();
        Duration waited = Duration.between(lastRequestAt, Instant.now(clock));
        if (!gap.isZero() && waited.compareTo(gap) < 0) {
            try {
                Thread.sleep(gap.minus(waited).toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting to call balldontlie", e);
            }
        }
        lastRequestAt = Instant.now(clock);
        StringBuilder uri = new StringBuilder(properties.getBalldontlieBaseUrl()).append(path);
        List<String> values = new ArrayList<>();
        char separator = '?';
        for (Map.Entry<String, String> param : params.entrySet()) {
            uri.append(separator).append(param.getKey())
                    .append("={v").append(values.size()).append('}');
            values.add(param.getValue());
            separator = '&';
        }
        JsonNode body = restClient.get()
                .uri(uri.toString(), values.toArray())
                .header("Authorization", properties.getBalldontlieApiKey())
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            throw new IllegalStateException("Empty response from balldontlie: " + path);
        }
        return body;
    }
}
