package com.familyhub.demo.seerr;

import com.familyhub.demo.config.SeerrProperties;
import com.familyhub.demo.dto.MovieAskDtos.AskRequest;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MovieAsk;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.MovieAskRepository;
import com.familyhub.demo.service.AlertDispatchService;
import com.familyhub.demo.service.FamilyEventBus;
import com.familyhub.demo.service.ParentPinService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Parents hear on their phones that a kid's movie ask waits (user, 2026-12-14). Only a new
 * waiting ask tells them: not their own ask, and not the same movie asked for again. The
 * tap opens the Approvals sheet, the one place to decide that a phone has.
 */
class MovieAskNotifyTest {
    private final SeerrClient seerr = mock(SeerrClient.class);
    private final MovieAskRepository asks = mock(MovieAskRepository.class);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final ParentPinService pins = mock(ParentPinService.class);
    private final AlertDispatchService dispatch = mock(AlertDispatchService.class);
    private final Family family = new Family();
    private final FamilyMember maya = new FamilyMember();
    private MovieAskService service;

    @BeforeEach
    void setUp() {
        SeerrProperties properties = new SeerrProperties();
        properties.setUrl("http://seerr.test:5055");
        properties.setApiKey("seerr-key");
        family.setId(UUID.randomUUID());
        maya.setId(UUID.randomUUID());
        maya.setName("Maya");
        when(members.findByFamily(family)).thenReturn(List.of(maya));
        when(asks.findFirstByFamilyIdAndTmdbIdAndStatus(any(), anyInt(), anyString())).thenReturn(Optional.empty());
        when(asks.save(any())).thenAnswer(call -> call.getArgument(0));
        service = new MovieAskService(seerr, properties, asks, members, pins, mock(FamilyEventBus.class),
                dispatch, Clock.systemUTC());
    }

    @Test
    void aNewWaitingAskTellsTheParentsWhoAskedForWhat() {
        service.ask(family, new AskRequest(20, "Elf Again", 2004, maya.getId()), null);
        verify(dispatch).notifyParents(eq(family), eq("Maya asked for a movie"),
                eq("Elf Again (2004) — tap to approve or decline"),
                eq("/?alerts=approvals"), eq("familyhub-approvals"));
    }

    @Test
    void anAskWithNobodyChosenAndNoYearStillReadsWell() {
        service.ask(family, new AskRequest(20, "Elf Again", null, null), null);
        verify(dispatch).notifyParents(eq(family), eq("Someone asked for a movie"),
                eq("Elf Again — tap to approve or decline"), anyString(), anyString());
    }

    @Test
    void askingAgainForAWaitingMovieDoesNotTellThemTwice() {
        when(asks.findFirstByFamilyIdAndTmdbIdAndStatus(family.getId(), 20, MovieAsk.WAITING))
                .thenReturn(Optional.of(waiting()));
        service.ask(family, new AskRequest(20, "Elf Again", 2004, maya.getId()), null);
        verifyNoInteractions(dispatch);
    }

    @Test
    void aParentsOwnAskTellsNobody() {
        when(pins.actsAsParent(eq(family), any())).thenReturn(true);
        service.ask(family, new AskRequest(20, "Elf Again", 2004, null), "pp_x");
        verify(seerr).request(20);
        verifyNoInteractions(dispatch);
    }

    @Test
    void decidingAnAskTellsNobody() {
        MovieAsk first = waiting();
        MovieAsk second = waiting();
        when(asks.findByIdAndFamilyId(first.getId(), family.getId())).thenReturn(Optional.of(first));
        when(asks.findByIdAndFamilyId(second.getId(), family.getId())).thenReturn(Optional.of(second));
        service.approve(family, first.getId(), "pp_x");
        service.decline(family, second.getId(), "pp_x");
        verifyNoInteractions(dispatch);
    }

    @Test
    void anAskSeerrRefusedTellsNobody() {
        when(pins.actsAsParent(eq(family), any())).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(seerr).request(anyInt());
        assertThatThrownBy(() -> service.ask(family, new AskRequest(20, "Elf Again", 2004, null), "pp_x"));
        verifyNoInteractions(dispatch);
    }

    private static MovieAsk waiting() {
        MovieAsk ask = new MovieAsk();
        ask.setId(UUID.randomUUID());
        ask.setTmdbId(20);
        ask.setTitle("Elf Again");
        ask.setStatus(MovieAsk.WAITING);
        return ask;
    }
}
