package com.familyhub.demo.sports;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** When each league's season starts, which is how far back a team's first sync reads. */
class SportsLeagueTest {

    @Test
    void aSeasonThatCrossesNewYearStartedTheYearBefore() {
        assertThat(SportsLeague.NFL.seasonStart(LocalDate.of(2027, 1, 10))).isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(SportsLeague.NBA.seasonStart(LocalDate.of(2027, 4, 1))).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(SportsLeague.COLLEGE_FOOTBALL.seasonStart(LocalDate.of(2026, 12, 16)))
                .isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(SportsLeague.MENS_COLLEGE_BASKETBALL.seasonStart(LocalDate.of(2026, 12, 16)))
                .isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void baseballsLastSeasonLastsUntilTheNextOneStarts() {
        assertThat(SportsLeague.MLB.seasonStart(LocalDate.of(2026, 12, 16))).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(SportsLeague.MLB.seasonStart(LocalDate.of(2027, 2, 28))).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(SportsLeague.MLB.seasonStart(LocalDate.of(2027, 3, 1))).isEqualTo(LocalDate.of(2027, 3, 1));
    }
}
