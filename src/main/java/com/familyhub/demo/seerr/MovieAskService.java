package com.familyhub.demo.seerr;

import com.familyhub.demo.config.SeerrProperties;
import com.familyhub.demo.dto.MovieAskDtos.AskRequest;
import com.familyhub.demo.dto.MovieAskDtos.AskResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.MovieAsk;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.MovieAskRepository;
import com.familyhub.demo.service.AlertDispatchService;
import com.familyhub.demo.service.FamilyEventBus;
import com.familyhub.demo.service.ParentPinService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Movie Night's "ask for a movie": search Seerr, and ask for a movie the family does not
 * have. A parent's ask (a parent unlocked on the device, or no parent PIN set at all) goes
 * to Seerr at once; anyone else's waits until a parent approves it with their PIN
 * (user, 2026-12-14).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MovieAskService {
    /** Sent and declined asks stay on the list this long, so a kid sees what became of theirs. */
    static final Duration RECENT = Duration.ofDays(7);
    /** Enough for any real wish list; stops a bored kid filling the parents' queue. */
    static final int MAX_WAITING = 20;
    private static final int MAX_QUERY = 100;
    private static final int MAX_TITLE = 200;
    private static final String TOPIC = "movie-asks";
    private static final Pattern POSTER_NAME = Pattern.compile("/[A-Za-z0-9_-]{1,80}\\.(jpg|png|webp)");

    private final SeerrClient seerrClient;
    private final SeerrProperties properties;
    private final MovieAskRepository askRepository;
    private final FamilyMemberRepository memberRepository;
    private final ParentPinService parentPinService;
    private final FamilyEventBus eventBus;
    private final AlertDispatchService alertDispatchService;
    private final Clock clock;

    /** True once Seerr's address and API key are set. */
    public boolean enabled() {
        return properties.isEnabled();
    }

    /**
     * Movies matching the words, with whether the family has or asked for each already.
     *
     * @throws BadRequestException         for empty or overlong words (400)
     * @throws ServiceUnavailableException when asking is not set up or Seerr does not answer (503)
     */
    public List<SeerrMovie> search(String query) {
        requireEnabled();
        String words = query == null ? "" : query.trim();
        if (words.isEmpty() || words.length() > MAX_QUERY) {
            throw new BadRequestException("Type 1-" + MAX_QUERY + " characters to search.");
        }
        try {
            return seerrClient.search(words);
        } catch (RestClientException e) {
            log.warn("Seerr search failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Seerr didn't answer. Try again in a minute.", e);
        }
    }

    /**
     * A found movie's poster.
     *
     * @throws ResourceNotFoundException   for a name that is not a plain image's, or no such poster (404)
     * @throws ServiceUnavailableException when asking is not set up or Seerr does not answer (503)
     */
    public SeerrImage poster(String posterPath) {
        requireEnabled();
        // The name becomes part of an address on Seerr: nothing but a file name may reach it.
        if (posterPath == null || !POSTER_NAME.matcher(posterPath).matches()) {
            throw new ResourceNotFoundException("No poster for that movie.");
        }
        try {
            return seerrClient.poster(posterPath)
                    .orElseThrow(() -> new ResourceNotFoundException("No poster for that movie."));
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException("No poster for that movie.");
        } catch (RestClientException e) {
            log.warn("Seerr poster failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Seerr didn't answer. Try again in a minute.", e);
        }
    }

    /**
     * Asks for one movie. With a parent's pass (or no parent PIN set) it goes to Seerr at
     * once, and an ask already waiting for the same movie is marked sent with it; otherwise
     * it waits and the parents are notified; asking again for a waiting movie returns that
     * ask and notifies nobody.
     *
     * @throws BadRequestException         for a bad movie, a member of another family, or a full queue (400)
     * @throws ServiceUnavailableException when asking is not set up or Seerr does not take it (503);
     *                                     nothing is kept then
     */
    @Transactional
    public AskResponse ask(Family family, AskRequest request, String parentPass) {
        requireEnabled();
        if (request == null || request.tmdbId() == null || request.tmdbId() <= 0) {
            throw new BadRequestException("Choose a movie from the search.");
        }
        String title = request.title() == null ? "" : request.title().trim();
        if (title.isEmpty() || title.length() > MAX_TITLE) {
            throw new BadRequestException("A movie needs a title of 1-" + MAX_TITLE + " characters.");
        }
        UUID askedBy = request.askedByMemberId();
        String asker = askedBy == null ? "Someone" : memberRepository.findByFamily(family).stream()
                .filter(m -> m.getId().equals(askedBy))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("That person is not in this family."))
                .getName();
        Instant now = Instant.now(clock);
        Optional<MovieAsk> waiting = askRepository.findFirstByFamilyIdAndTmdbIdAndStatus(
                family.getId(), request.tmdbId(), MovieAsk.WAITING);

        if (parentPinService.actsAsParent(family, parentPass)) {
            send(request.tmdbId());
            MovieAsk ask = waiting.orElseGet(() -> newAsk(family, request.tmdbId(), title, request.year(), askedBy, now));
            ask.setStatus(MovieAsk.SENT);
            ask.setDecidedAt(now);
            return saved(family, ask);
        }
        if (waiting.isPresent()) {
            return AskResponse.of(waiting.get());
        }
        if (askRepository.countByFamilyIdAndStatus(family.getId(), MovieAsk.WAITING) >= MAX_WAITING) {
            throw new BadRequestException(MAX_WAITING + " asks are already waiting for a parent.");
        }
        MovieAsk ask = newAsk(family, request.tmdbId(), title, request.year(), askedBy, now);
        ask.setStatus(MovieAsk.WAITING);
        AskResponse response = saved(family, ask);
        notifyParents(family, asker, ask);
        return response;
    }

    /** Waiting asks, then the last week's sent and declined ones, newest first. */
    @Transactional(readOnly = true)
    public List<AskResponse> list(Family family) {
        List<AskResponse> asks = new ArrayList<>();
        askRepository.findByFamilyIdAndStatusOrderByCreatedAtDesc(family.getId(), MovieAsk.WAITING)
                .forEach(a -> asks.add(AskResponse.of(a)));
        askRepository.findByFamilyIdAndCreatedAtAfterOrderByCreatedAtDesc(family.getId(),
                        Instant.now(clock).minus(RECENT)).stream()
                .filter(a -> !MovieAsk.WAITING.equals(a.getStatus()))
                .forEach(a -> asks.add(AskResponse.of(a)));
        return asks;
    }

    /**
     * A parent approves a waiting ask, which sends it to Seerr.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's pass (403)
     * @throws ResourceNotFoundException   for an ask of another family's (404)
     * @throws ConflictException           when it was decided already (409)
     * @throws ServiceUnavailableException when Seerr does not take it; it stays waiting (503)
     */
    @Transactional
    public AskResponse approve(Family family, UUID id, String parentPass) {
        MovieAsk ask = waitingAsk(family, id, parentPass);
        send(ask.getTmdbId());
        ask.setStatus(MovieAsk.SENT);
        ask.setDecidedAt(Instant.now(clock));
        return saved(family, ask);
    }

    /**
     * A parent declines a waiting ask.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's pass (403)
     * @throws ResourceNotFoundException for an ask of another family's (404)
     * @throws ConflictException         when it was decided already (409)
     */
    @Transactional
    public AskResponse decline(Family family, UUID id, String parentPass) {
        MovieAsk ask = waitingAsk(family, id, parentPass);
        ask.setStatus(MovieAsk.DECLINED);
        ask.setDecidedAt(Instant.now(clock));
        return saved(family, ask);
    }

    private MovieAsk waitingAsk(Family family, UUID id, String parentPass) {
        requireEnabled();
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        MovieAsk ask = askRepository.findByIdAndFamilyId(id, family.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Movie ask", id));
        if (!MovieAsk.WAITING.equals(ask.getStatus())) {
            throw new ConflictException("This ask was decided already.");
        }
        return ask;
    }

    private void send(int tmdbId) {
        try {
            seerrClient.request(tmdbId);
        } catch (RestClientException e) {
            log.warn("Seerr request for TMDB {} failed: {}", tmdbId, e.getMessage());
            throw new ServiceUnavailableException("Seerr didn't take the ask. Try again in a minute.", e);
        }
    }

    private static MovieAsk newAsk(Family family, int tmdbId, String title, Integer year, UUID askedBy, Instant now) {
        MovieAsk ask = new MovieAsk();
        ask.setFamilyId(family.getId());
        ask.setTmdbId(tmdbId);
        ask.setTitle(title);
        ask.setYear(year);
        ask.setAskedByMemberId(askedBy);
        ask.setCreatedAt(now);
        return ask;
    }

    private AskResponse saved(Family family, MovieAsk ask) {
        AskResponse response = AskResponse.of(askRepository.save(ask));
        eventBus.publish(family.getId(), TOPIC);
        return response;
    }

    /** Opens the Approvals sheet, not Movie Night: phones have no Movie Night card. */
    private void notifyParents(Family family, String asker, MovieAsk ask) {
        String movie = ask.getYear() == null ? ask.getTitle() : ask.getTitle() + " (" + ask.getYear() + ")";
        alertDispatchService.notifyParents(family, asker + " asked for a movie",
                movie + " — tap to approve or decline", "/?alerts=approvals", "familyhub-approvals");
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw new ServiceUnavailableException("Asking for movies is not set up.");
        }
    }
}
