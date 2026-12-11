package com.familyhub.demo.controller;

import com.familyhub.demo.config.SecurityConfig;
import com.familyhub.demo.dto.ParentPinRequest;
import com.familyhub.demo.dto.WeatherDetailResponse;
import com.familyhub.demo.dto.WeatherPlaceRequest;
import com.familyhub.demo.dto.WeatherPlaceResponse;
import com.familyhub.demo.dto.WeatherResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.security.JwtAuthenticationEntryPoint;
import com.familyhub.demo.security.JwtAuthenticationFilter;
import com.familyhub.demo.security.WithMockFamily;
import com.familyhub.demo.service.FamilyService;
import com.familyhub.demo.service.JwtService;
import com.familyhub.demo.service.WeatherPlaceService;
import com.familyhub.demo.service.WeatherService;
import com.familyhub.demo.weather.WeatherPlacePoint;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WeatherController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class})
@ActiveProfiles("test")
class WeatherControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    JwtService jwtService;

    @MockitoBean
    FamilyService familyService;

    @MockitoBean
    WeatherService weatherService;

    @MockitoBean
    WeatherPlaceService weatherPlaceService;

    private static final UUID OMAHA = UUID.fromString("00000000-0000-0000-0000-00000000a0a0");
    private static final UUID MOM = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    @Test
    @WithMockFamily
    void currentWeather_returnsForecast() throws Exception {
        given(weatherService.currentWeather(any(Family.class))).willReturn(Optional.of(new WeatherResponse(
                "San Diego, California",
                Instant.parse("2026-10-23T18:00:00Z"),
                new WeatherResponse.CurrentWeather(72, 2, "Partly cloudy", true),
                List.of(new WeatherResponse.DailyWeather(LocalDate.of(2026, 10, 23), 2, "Partly cloudy", 75, 61, 10))
        )));

        mockMvc.perform(get("/api/weather"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location").value("San Diego, California"))
                .andExpect(jsonPath("$.data.current.temperature").value(72))
                .andExpect(jsonPath("$.data.daily[0].date").value("2026-10-23"))
                .andExpect(jsonPath("$.data.daily[0].high").value(75));
    }

    @Test
    @WithMockFamily
    void currentWeather_withoutLocation_returns204() throws Exception {
        given(weatherService.currentWeather(any(Family.class))).willReturn(Optional.empty());

        mockMvc.perform(get("/api/weather"))
                .andExpect(status().isNoContent());
    }

    @Test
    void currentWeather_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/weather"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.httpStatus").value(401));
    }

    @Test
    @WithMockFamily
    void places_listsTheDefaultFirst() throws Exception {
        given(weatherPlaceService.list(any(Family.class))).willReturn(List.of(
                new WeatherPlaceResponse(null, "San Diego, California", true),
                new WeatherPlaceResponse(OMAHA, "Omaha, Nebraska", false)));

        mockMvc.perform(get("/api/weather/places"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("San Diego, California"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[1].id").value(OMAHA.toString()))
                .andExpect(jsonPath("$.data[1].isDefault").value(false));
    }

    @Test
    @WithMockFamily
    void addPlace_passesTheQueryAndPinAndReturns201() throws Exception {
        given(weatherPlaceService.add(any(Family.class), eq(new WeatherPlaceRequest("Omaha, NE", MOM, "1234"))))
                .willReturn(new WeatherPlaceResponse(OMAHA, "Omaha, Nebraska", false));

        mockMvc.perform(post("/api/weather/places")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\": \"Omaha, NE\", \"approverMemberId\": \"" + MOM + "\", \"pin\": \"1234\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Omaha, Nebraska"));
    }

    @Test
    @WithMockFamily
    void addPlace_withoutAQuery_is400() throws Exception {
        mockMvc.perform(post("/api/weather/places")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\": \" \", \"approverMemberId\": \"" + MOM + "\", \"pin\": \"1234\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(weatherPlaceService);
    }

    @Test
    @WithMockFamily
    void removePlace_takesThePinInTheBodyAndReturns204() throws Exception {
        mockMvc.perform(delete("/api/weather/places/{id}", OMAHA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + MOM + "\", \"pin\": \"1234\"}"))
                .andExpect(status().isNoContent());
        verify(weatherPlaceService).remove(any(Family.class), eq(OMAHA), eq(new ParentPinRequest(MOM, "1234")));
    }

    @Test
    @WithMockFamily
    void makeDefault_returnsTheNewList() throws Exception {
        given(weatherPlaceService.makeDefault(any(Family.class), eq(OMAHA), eq(new ParentPinRequest(MOM, "1234"))))
                .willReturn(List.of(new WeatherPlaceResponse(null, "Omaha, Nebraska", true)));

        mockMvc.perform(post("/api/weather/places/{id}/default", OMAHA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approverMemberId\": \"" + MOM + "\", \"pin\": \"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Omaha, Nebraska"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));
    }

    @Test
    @WithMockFamily
    void detail_withoutAPlace_isTheDefault() throws Exception {
        WeatherPlacePoint sanDiego = new WeatherPlacePoint("San Diego, California", 32.7678, -117.0231);
        given(weatherPlaceService.point(any(Family.class), isNull())).willReturn(Optional.of(sanDiego));
        given(weatherService.detail(sanDiego)).willReturn(sampleDetail("San Diego, California"));

        mockMvc.perform(get("/api/weather/detail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location").value("San Diego, California"))
                .andExpect(jsonPath("$.data.current.windDirection").value("W"))
                .andExpect(jsonPath("$.data.hourly[0].time").value("2026-12-11T15:00:00"))
                .andExpect(jsonPath("$.data.daily[0].sunrise").value("06:42:00"));
    }

    @Test
    @WithMockFamily
    void detail_forASavedPlace() throws Exception {
        WeatherPlacePoint omaha = new WeatherPlacePoint("Omaha, Nebraska", 41.2565, -95.9345);
        given(weatherPlaceService.point(any(Family.class), eq(OMAHA))).willReturn(Optional.of(omaha));
        given(weatherService.detail(omaha)).willReturn(sampleDetail("Omaha, Nebraska"));

        mockMvc.perform(get("/api/weather/detail").param("place", OMAHA.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location").value("Omaha, Nebraska"));
    }

    @Test
    @WithMockFamily
    void detail_withNoDefaultSet_returns204() throws Exception {
        given(weatherPlaceService.point(any(Family.class), isNull())).willReturn(Optional.empty());

        mockMvc.perform(get("/api/weather/detail"))
                .andExpect(status().isNoContent());
    }

    private static WeatherDetailResponse sampleDetail(String location) {
        return new WeatherDetailResponse(
                location, "America/Los_Angeles", Instant.parse("2026-12-11T23:00:00Z"),
                new WeatherDetailResponse.Current(64, 63, 55, 8, 14, "W", 2, 0.0, 1, "Mainly clear", true),
                List.of(new WeatherDetailResponse.Hour(LocalDateTime.of(2026, 12, 11, 15, 0), 64, 1, "Mainly clear", true, 0)),
                List.of(new WeatherDetailResponse.Day(LocalDate.of(2026, 12, 11), 1, "Mainly clear", 67, 48, 0, 0.0, 4, 11,
                        LocalTime.of(6, 42), LocalTime.of(16, 44))));
    }
}
