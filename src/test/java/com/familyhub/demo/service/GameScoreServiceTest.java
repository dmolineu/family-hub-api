package com.familyhub.demo.service;

import com.familyhub.demo.dto.GameScoreRequest;
import com.familyhub.demo.dto.GameScoreResult;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.GameBestScore;
import com.familyhub.demo.model.GameSession;
import com.familyhub.demo.repository.GameBestScoreRepository;
import com.familyhub.demo.repository.GameSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameScoreServiceTest {

    private final GameSessionRepository sessionRepository = mock(GameSessionRepository.class);
    private final GameBestScoreRepository scoreRepository = mock(GameBestScoreRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-13T16:00:00Z"), ZoneOffset.UTC);
    private final GameScoreService service = new GameScoreService(sessionRepository, scoreRepository, clock);

    @ParameterizedTest
    @ValueSource(strings = {
            "fruit-chop",
            "mole-bop",
            "brick-breaker",
            "bubble-pop",
            "slide-merge",
            "pupduku",
            "tag-team-dash",
            "treasure-drop",
            "castle-keep",
            "rainbow-bridge",
            "pancake-rush",
            "garden-grow"
    })
    void acceptsEveryScoredHubGame(String game) {
        Family family = new Family();
        family.setId(UUID.randomUUID());
        FamilyMember kid = new FamilyMember();
        kid.setId(UUID.randomUUID());
        kid.setFamily(family);
        UUID sessionId = UUID.randomUUID();
        GameSession session = new GameSession();
        session.setId(sessionId);
        session.setFamily(family);
        session.setMember(kid);
        session.setStartedAt(clock.instant().minusSeconds(60));
        session.setEndsAt(clock.instant().plusSeconds(300));

        when(sessionRepository.findByIdAndFamily(sessionId, family)).thenReturn(Optional.of(session));
        when(scoreRepository.findByMemberAndGame(kid, game)).thenReturn(Optional.empty());
        when(scoreRepository.save(any(GameBestScore.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scoreRepository.findBestOfOthers(family, game, kid)).thenReturn(null);

        GameScoreResult result = service.record(family, sessionId, new GameScoreRequest(game, 120));
        assertThat(result.game()).isEqualTo(game);
        assertThat(result.best()).isEqualTo(120);
        assertThat(result.newBest()).isTrue();
        assertThat(result.familyRecord()).isTrue();
    }

    @Test
    void rejectsUnscoredGames() {
        Family family = new Family();
        UUID sessionId = UUID.randomUUID();
        assertThatThrownBy(() -> service.record(family, sessionId, new GameScoreRequest("air-hockey", 7)))
                .isInstanceOf(BadRequestException.class);
    }
}
