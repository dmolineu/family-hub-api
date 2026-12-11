package com.familyhub.demo.service;

import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.WeatherPlaceRequest;
import com.familyhub.demo.dto.WeatherPlaceResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.WeatherPlace;
import com.familyhub.demo.repository.FamilyRepository;
import com.familyhub.demo.repository.WeatherPlaceRepository;
import com.familyhub.demo.weather.GeoLocation;
import com.familyhub.demo.weather.WeatherPlacePoint;
import com.familyhub.demo.weather.WeatherProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The places on the Weather screen (user, 2026-12-11).
 *
 * <p>The default place is the family's own weather location, which the Home card and the
 * screensaver read, so it has no row here. Every other tracked place is a
 * {@link WeatherPlace}. Making one of them the default swaps it with the family's
 * location, so the old default stays tracked. Adding, removing and swapping need a
 * parent's PIN, like Settings; looking needs nothing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WeatherPlaceService {
    /** Enough for family and trips; keeps one screen from fanning out to dozens of forecasts. */
    static final int MAX_PLACES = 12;

    private final WeatherPlaceRepository placeRepository;
    private final FamilyRepository familyRepository;
    private final WeatherProvider weatherProvider;
    private final ParentPinService parentPinService;

    /**
     * The default first (when one is set), then the saved places, oldest first.
     *
     * @param principal the signed-in family
     * @return the places to show as tabs on the Weather screen
     */
    public List<WeatherPlaceResponse> list(Family principal) {
        Family family = load(principal);
        List<WeatherPlaceResponse> places = new ArrayList<>();
        if (hasDefault(family)) {
            places.add(new WeatherPlaceResponse(null, family.getWeatherLocation(), true));
        }
        placeRepository.findByFamilyIdOrderByCreatedAtAsc(family.getId())
                .forEach(place -> places.add(new WeatherPlaceResponse(place.getId(), place.getName(), false)));
        return places;
    }

    /**
     * Adds a place to track, after a parent's PIN. With no default yet, it becomes the
     * default (the family's own weather location) instead of a saved place.
     *
     * @throws org.springframework.security.access.AccessDeniedException for a wrong PIN (403)
     * @throws BadRequestException  when the place is unknown or the list is full (400)
     * @throws ConflictException    when the place is already tracked (409)
     */
    @Transactional
    public WeatherPlaceResponse add(Family principal, WeatherPlaceRequest request) {
        Family family = load(principal);
        parentPinService.verify(family, request.approverMemberId(), request.pin());
        List<WeatherPlace> saved = placeRepository.findByFamilyIdOrderByCreatedAtAsc(family.getId());
        if (saved.size() >= MAX_PLACES) {
            throw new BadRequestException("You can track up to " + MAX_PLACES + " places. Remove one first.");
        }
        GeoLocation location = geocode(request.query().trim());
        String name = location.displayName();
        boolean tracked = (hasDefault(family) && name.equalsIgnoreCase(family.getWeatherLocation()))
                || saved.stream().anyMatch(place -> place.getName().equalsIgnoreCase(name));
        if (tracked) {
            throw new ConflictException(name + " is already on the Weather screen.");
        }
        if (!hasDefault(family)) {
            // The first place a family adds is the one Home and the screensaver show.
            family.setWeatherLocation(name);
            family.setLatitude(location.latitude());
            family.setLongitude(location.longitude());
            familyRepository.save(family);
            log.info("Weather default set from the Weather screen, familyId={}", family.getId());
            return new WeatherPlaceResponse(null, name, true);
        }
        WeatherPlace place = placeRepository.save(newPlace(family.getId(), name, location.latitude(), location.longitude()));
        log.info("Weather place added, familyId={}, placeId={}", family.getId(), place.getId());
        return new WeatherPlaceResponse(place.getId(), place.getName(), false);
    }

    /**
     * Stops tracking a saved place, after a parent's PIN. The default cannot be removed
     * here: it has no id (clear it in Settings → Weather &amp; Sports).
     *
     * @throws ResourceNotFoundException when the family has no such place (404)
     */
    @Transactional
    public void remove(Family principal, UUID id, ParentPinRequest request) {
        Family family = load(principal);
        parentPinService.verify(family, request.approverMemberId(), request.pin());
        WeatherPlace place = requirePlace(family.getId(), id);
        placeRepository.delete(place);
        log.info("Weather place removed, familyId={}, placeId={}", family.getId(), id);
    }

    /**
     * Makes a saved place the family's default, after a parent's PIN. The old default
     * becomes a saved place, so nothing the family tracked is lost.
     *
     * @return the places in their new order
     * @throws ResourceNotFoundException when the family has no such place (404)
     */
    @Transactional
    public List<WeatherPlaceResponse> makeDefault(Family principal, UUID id, ParentPinRequest request) {
        Family family = load(principal);
        parentPinService.verify(family, request.approverMemberId(), request.pin());
        WeatherPlace chosen = requirePlace(family.getId(), id);

        if (hasDefault(family)) {
            placeRepository.save(newPlace(family.getId(), family.getWeatherLocation(),
                    family.getLatitude(), family.getLongitude()));
        }
        family.setWeatherLocation(chosen.getName());
        family.setLatitude(chosen.getLatitude());
        family.setLongitude(chosen.getLongitude());
        familyRepository.save(family);
        placeRepository.delete(chosen);
        log.info("Weather default changed, familyId={}, from placeId={}", family.getId(), id);
        return list(family);
    }

    /**
     * The point to forecast: the family's default when {@code id} is null, otherwise that
     * saved place.
     *
     * @return empty when the default is asked for and none is set
     * @throws ResourceNotFoundException when the family has no place with that id (404)
     */
    public Optional<WeatherPlacePoint> point(Family principal, UUID id) {
        if (id != null) {
            WeatherPlace place = requirePlace(principal.getId(), id);
            return Optional.of(new WeatherPlacePoint(place.getName(), place.getLatitude(), place.getLongitude()));
        }
        Family family = load(principal);
        if (!hasDefault(family)) {
            return Optional.empty();
        }
        return Optional.of(new WeatherPlacePoint(family.getWeatherLocation(), family.getLatitude(), family.getLongitude()));
    }

    /** The principal from the token may be stale; read the family as it is now. */
    private Family load(Family principal) {
        return familyRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Family", principal.getId()));
    }

    private static boolean hasDefault(Family family) {
        return family.getLatitude() != null && family.getLongitude() != null && family.getWeatherLocation() != null;
    }

    private WeatherPlace requirePlace(UUID familyId, UUID id) {
        return placeRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> new ResourceNotFoundException("Weather place", id));
    }

    private GeoLocation geocode(String query) {
        Optional<GeoLocation> place;
        try {
            place = weatherProvider.geocode(query);
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("Could not look up that location right now; try again later.", ex);
        }
        return place.orElseThrow(() -> new BadRequestException(
                "Could not find that location. Try a city and state, or a postal code."));
    }

    private static WeatherPlace newPlace(UUID familyId, String name, double latitude, double longitude) {
        WeatherPlace place = new WeatherPlace();
        place.setFamilyId(familyId);
        place.setName(name);
        place.setLatitude(latitude);
        place.setLongitude(longitude);
        return place;
    }
}
