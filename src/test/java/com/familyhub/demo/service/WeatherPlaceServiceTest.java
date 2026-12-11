package com.familyhub.demo.service;

import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.WeatherPlaceRequest;
import com.familyhub.demo.dto.WeatherPlaceResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.WeatherPlace;
import com.familyhub.demo.repository.FamilyRepository;
import com.familyhub.demo.repository.WeatherPlaceRepository;
import com.familyhub.demo.weather.GeoLocation;
import com.familyhub.demo.weather.WeatherPlacePoint;
import com.familyhub.demo.weather.WeatherProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.familyhub.demo.TestDataFactory.FAMILY_ID;
import static com.familyhub.demo.TestDataFactory.createFamily;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeatherPlaceServiceTest {
    private static final UUID MOM = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final String PIN = "1234";

    @Mock
    private WeatherPlaceRepository placeRepository;
    @Mock
    private FamilyRepository familyRepository;
    @Mock
    private WeatherProvider weatherProvider;
    @Mock
    private ParentPinService parentPinService;

    private WeatherPlaceService service;
    private Family family;

    @BeforeEach
    void setUp() {
        service = new WeatherPlaceService(placeRepository, familyRepository, weatherProvider, parentPinService);
        family = createFamily();
        family.setWeatherLocation("San Diego, California");
        family.setLatitude(32.7678);
        family.setLongitude(-117.0231);
    }

    @Test
    void list_putsTheFamilyDefaultFirstThenTheSavedPlaces() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        WeatherPlace omaha = place("Omaha, Nebraska", 41.2565, -95.9345);
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of(omaha));

        List<WeatherPlaceResponse> places = service.list(family);

        assertThat(places).extracting(WeatherPlaceResponse::name)
                .containsExactly("San Diego, California", "Omaha, Nebraska");
        assertThat(places.get(0).id()).isNull();
        assertThat(places.get(0).isDefault()).isTrue();
        assertThat(places.get(1).id()).isEqualTo(omaha.getId());
        assertThat(places.get(1).isDefault()).isFalse();
    }

    @Test
    void list_withoutADefault_listsOnlyTheSavedPlaces() {
        family.setWeatherLocation(null);
        family.setLatitude(null);
        family.setLongitude(null);
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of());

        assertThat(service.list(family)).isEmpty();
    }

    @Test
    void add_checksTheParentPinThenGeocodesAndSaves() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(weatherProvider.geocode("Monterey, CA")).thenReturn(Optional.of(
                new GeoLocation("Monterey", "California", "United States", 36.6002, -121.8947, "America/Los_Angeles")));
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of());
        when(placeRepository.save(any(WeatherPlace.class))).thenAnswer(inv -> {
            WeatherPlace saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        WeatherPlaceResponse added = service.add(family, new WeatherPlaceRequest("Monterey, CA", MOM, PIN));

        verify(parentPinService).verify(family, MOM, PIN);
        assertThat(added.name()).isEqualTo("Monterey, California");
        assertThat(added.isDefault()).isFalse();
        ArgumentCaptor<WeatherPlace> saved = ArgumentCaptor.forClass(WeatherPlace.class);
        verify(placeRepository).save(saved.capture());
        assertThat(saved.getValue().getFamilyId()).isEqualTo(FAMILY_ID);
        assertThat(saved.getValue().getLatitude()).isEqualTo(36.6002);
        assertThat(saved.getValue().getLongitude()).isEqualTo(-121.8947);
    }

    @Test
    void add_withNoDefault_makesThePlaceTheDefault() {
        family.setWeatherLocation(null);
        family.setLatitude(null);
        family.setLongitude(null);
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(weatherProvider.geocode("Omaha, NE")).thenReturn(Optional.of(
                new GeoLocation("Omaha", "Nebraska", "United States", 41.2565, -95.9345, "America/Chicago")));
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of());

        WeatherPlaceResponse added = service.add(family, new WeatherPlaceRequest("Omaha, NE", MOM, PIN));

        assertThat(added.id()).isNull();
        assertThat(added.isDefault()).isTrue();
        assertThat(family.getWeatherLocation()).isEqualTo("Omaha, Nebraska");
        assertThat(family.getLatitude()).isEqualTo(41.2565);
        verify(familyRepository).save(family);
        verify(placeRepository, never()).save(any());
    }

    @Test
    void add_withAWrongPin_changesNothing() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        doThrow(new AccessDeniedException("Wrong PIN")).when(parentPinService).verify(family, MOM, "0000");

        assertThatThrownBy(() -> service.add(family, new WeatherPlaceRequest("Omaha", MOM, "0000")))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(weatherProvider);
        verify(placeRepository, never()).save(any());
    }

    @Test
    void add_anUnknownPlace_isABadRequest() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(weatherProvider.geocode("zzzz")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.add(family, new WeatherPlaceRequest("zzzz", MOM, PIN)))
                .isInstanceOf(BadRequestException.class);
        verify(placeRepository, never()).save(any());
    }

    @Test
    void add_aPlaceAlreadyTracked_isAConflict() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(weatherProvider.geocode("San Diego")).thenReturn(Optional.of(
                new GeoLocation("San Diego", "California", "United States", 32.7678, -117.0231, "America/Los_Angeles")));

        assertThatThrownBy(() -> service.add(family, new WeatherPlaceRequest("San Diego", MOM, PIN)))
                .isInstanceOf(ConflictException.class);
        verify(placeRepository, never()).save(any());
    }

    @Test
    void add_pastTheLimit_isABadRequest() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        List<WeatherPlace> full = java.util.stream.IntStream.range(0, WeatherPlaceService.MAX_PLACES)
                .mapToObj(i -> place("Place " + i, i, i)).toList();
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(full);

        assertThatThrownBy(() -> service.add(family, new WeatherPlaceRequest("Omaha", MOM, PIN)))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(weatherProvider);
    }

    @Test
    void remove_checksThePinAndDeletesOnlyTheFamilysOwnPlace() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        WeatherPlace omaha = place("Omaha, Nebraska", 41.2565, -95.9345);
        when(placeRepository.findByIdAndFamilyId(omaha.getId(), FAMILY_ID)).thenReturn(Optional.of(omaha));

        service.remove(family, omaha.getId(), new ParentPinRequest(MOM, PIN));

        verify(parentPinService).verify(family, MOM, PIN);
        verify(placeRepository).delete(omaha);
    }

    @Test
    void remove_someoneElsesPlace_isNotFound() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        UUID other = UUID.randomUUID();
        when(placeRepository.findByIdAndFamilyId(other, FAMILY_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.remove(family, other, new ParentPinRequest(MOM, PIN)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(placeRepository, never()).delete(any());
    }

    @Test
    void makeDefault_swapsThePlaceWithTheOldDefault() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        WeatherPlace omaha = place("Omaha, Nebraska", 41.2565, -95.9345);
        when(placeRepository.findByIdAndFamilyId(omaha.getId(), FAMILY_ID)).thenReturn(Optional.of(omaha));
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of());

        service.makeDefault(family, omaha.getId(), new ParentPinRequest(MOM, PIN));

        verify(parentPinService).verify(family, MOM, PIN);
        assertThat(family.getWeatherLocation()).isEqualTo("Omaha, Nebraska");
        assertThat(family.getLatitude()).isEqualTo(41.2565);
        assertThat(family.getLongitude()).isEqualTo(-95.9345);
        verify(familyRepository).save(family);
        verify(placeRepository).delete(omaha);
        // The old default stays tracked as a saved place.
        ArgumentCaptor<WeatherPlace> kept = ArgumentCaptor.forClass(WeatherPlace.class);
        verify(placeRepository).save(kept.capture());
        assertThat(kept.getValue().getName()).isEqualTo("San Diego, California");
        assertThat(kept.getValue().getLatitude()).isEqualTo(32.7678);
        assertThat(kept.getValue().getFamilyId()).isEqualTo(FAMILY_ID);
    }

    @Test
    void makeDefault_withNoOldDefault_savesNothingBack() {
        family.setWeatherLocation(null);
        family.setLatitude(null);
        family.setLongitude(null);
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        WeatherPlace omaha = place("Omaha, Nebraska", 41.2565, -95.9345);
        when(placeRepository.findByIdAndFamilyId(omaha.getId(), FAMILY_ID)).thenReturn(Optional.of(omaha));
        when(placeRepository.findByFamilyIdOrderByCreatedAtAsc(FAMILY_ID)).thenReturn(List.of());

        service.makeDefault(family, omaha.getId(), new ParentPinRequest(MOM, PIN));

        assertThat(family.getWeatherLocation()).isEqualTo("Omaha, Nebraska");
        verify(placeRepository, never()).save(any());
    }

    @Test
    void makeDefault_withAWrongPin_changesNothing() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        UUID id = UUID.randomUUID();
        doThrow(new AccessDeniedException("Wrong PIN")).when(parentPinService).verify(family, MOM, "0000");

        assertThatThrownBy(() -> service.makeDefault(family, id, new ParentPinRequest(MOM, "0000")))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(family.getWeatherLocation()).isEqualTo("San Diego, California");
        verify(familyRepository, never()).save(any());
    }

    @Test
    void point_withNoId_isTheFamilyDefault() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));

        Optional<WeatherPlacePoint> point = service.point(family, null);

        assertThat(point).contains(new WeatherPlacePoint("San Diego, California", 32.7678, -117.0231));
    }

    @Test
    void point_withNoIdAndNoDefault_isEmpty() {
        family.setLatitude(null);
        family.setLongitude(null);
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));

        assertThat(service.point(family, null)).isEmpty();
    }

    @Test
    void point_withAnId_isThatSavedPlace() {
        WeatherPlace omaha = place("Omaha, Nebraska", 41.2565, -95.9345);
        when(placeRepository.findByIdAndFamilyId(eq(omaha.getId()), eq(FAMILY_ID))).thenReturn(Optional.of(omaha));

        assertThat(service.point(family, omaha.getId()))
                .contains(new WeatherPlacePoint("Omaha, Nebraska", 41.2565, -95.9345));
    }

    @Test
    void point_withAnUnknownId_isNotFound() {
        UUID unknown = UUID.randomUUID();
        when(placeRepository.findByIdAndFamilyId(unknown, FAMILY_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.point(family, unknown)).isInstanceOf(ResourceNotFoundException.class);
    }

    private static WeatherPlace place(String name, double latitude, double longitude) {
        WeatherPlace place = new WeatherPlace();
        place.setId(UUID.randomUUID());
        place.setFamilyId(FAMILY_ID);
        place.setName(name);
        place.setLatitude(latitude);
        place.setLongitude(longitude);
        return place;
    }
}
