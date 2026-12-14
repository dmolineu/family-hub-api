package com.familyhub.demo.autodraft;

import com.familyhub.demo.dto.MealBoardResponse;
import com.familyhub.demo.dto.MealDayResponse;
import com.familyhub.demo.dto.MealSlotEntryResponse;
import com.familyhub.demo.dto.MealSlotResponse;
import com.familyhub.demo.dto.RecipeSummaryResponse;
import com.familyhub.demo.dto.UpsertMealSlotRequest;
import com.familyhub.demo.dto.calendar.CalendarEventResponse;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.mealie.MealieService;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.MealEntrySourceType;
import com.familyhub.demo.model.MealSlotRole;
import com.familyhub.demo.model.MealType;
import com.familyhub.demo.service.CalendarQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Auto-Draft Week (plan PLAN-2026-12-13-phase5.md, step 5): Claude proposes dinners for
 * the open evenings of a week from the family's Mealie recipes. Only busy or free per
 * evening leaves the house (never an event's title), the preview never names a recipe
 * the family does not have, and applying never overwrites a dinner already planned.
 */
class AutoDraftServiceTest {
    private static final LocalDate WEEK = LocalDate.of(2026, 12, 13); // a Sunday
    private static final UUID TACOS = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SOUP = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PASTA = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private final ObjectMapper json = JsonMapper.builder().build();
    private MealieService mealie;
    private CalendarQueryService calendar;
    private AutoDraftPlanner planner;
    private AutoDraftService service;
    private Family family;

    @BeforeEach
    void setUp() {
        mealie = mock(MealieService.class);
        calendar = mock(CalendarQueryService.class);
        planner = mock(AutoDraftPlanner.class);
        service = new AutoDraftService(mealie, calendar, planner);
        family = new Family();
        family.setTimezone("America/Los_Angeles");
        given(mealie.isEnabled()).willReturn(true);
        given(planner.configured()).willReturn(true);
        given(mealie.listRecipes()).willReturn(List.of(
                recipe(TACOS, "Fish Tacos", "quick", "mexican"),
                recipe(SOUP, "Taco Soup", "soup"),
                recipe(PASTA, "Baked Ziti")));
        given(mealie.getMealBoard(WEEK)).willReturn(board(WEEK, 2, "Leftovers night"));
        given(mealie.getMealBoard(WEEK.minusDays(7))).willReturn(board(WEEK.minusDays(7), 4, "Baked Ziti"));
        given(mealie.getMealBoard(WEEK.minusDays(14))).willReturn(board(WEEK.minusDays(14), -1, null));
        given(calendar.eventsFor(any(), eq(WEEK), eq(WEEK.plusDays(6)), eq(null))).willReturn(List.of(
                // Monday 5:30-6:30 PM Pacific: a busy evening.
                event("Maya's piano recital", false, "2026-12-15T01:30:00Z", "2026-12-15T02:30:00Z"),
                // Thursday morning: not the evening.
                event("Dentist", false, "2026-12-17T17:00:00Z", "2026-12-17T18:00:00Z"),
                // Wednesday all day: not counted.
                event("Grandma visits", true, "2026-12-16", "2026-12-17")));
    }

    @Test
    void sendsOnlyBusyOrFreeEveningsTheRecipesAndRecentDinners() {
        given(planner.plan(anyString(), anyString(), anyMap())).willReturn(output("""
                {"days": []}"""));

        service.preview(family, WEEK);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(planner).plan(anyString(), prompt.capture(), anyMap());
        String sent = prompt.getValue();
        assertThat(sent).contains("2026-12-14 Monday: busy evening");
        assertThat(sent).contains("2026-12-16 Wednesday: free evening");
        assertThat(sent).contains("2026-12-17 Thursday: free evening");
        assertThat(sent).contains(TACOS + " | Fish Tacos | quick, mexican");
        assertThat(sent).contains("Baked Ziti");
        assertThat(sent).doesNotContain("piano", "Dentist", "Grandma", "Maya");
    }

    @Test
    void leavesOutDaysThatAlreadyHaveADinner() {
        given(planner.plan(anyString(), anyString(), anyMap())).willReturn(output("""
                {"days": []}"""));

        service.preview(family, WEEK);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(planner).plan(anyString(), prompt.capture(), anyMap());
        assertThat(prompt.getValue()).doesNotContain("2026-12-15 Tuesday");
    }

    @Test
    void previewKeepsOnlyRealRecipesOnOpenDaysOncePerDay() {
        given(planner.plan(anyString(), anyString(), anyMap())).willReturn(output("""
                {"days": [
                  {"date": "2026-12-14", "recipeId": "%s", "reason": "Quick for a busy night"},
                  {"date": "2026-12-14", "recipeId": "%s", "reason": "Second pick for the same day"},
                  {"date": "2026-12-15", "recipeId": "%s", "reason": "Tuesday already has a dinner"},
                  {"date": "2026-12-16", "recipeId": "not-a-recipe", "reason": "Made up"},
                  {"date": "2026-12-25", "recipeId": "%s", "reason": "Outside the week"},
                  {"date": "2026-12-17", "recipeId": "%s", "reason": "Warm soup"}]}"""
                .formatted(TACOS, SOUP, PASTA, PASTA, SOUP)));

        AutoDraftPreview preview = service.preview(family, WEEK);

        assertThat(preview.days()).extracting(AutoDraftPreview.Day::date, AutoDraftPreview.Day::recipeTitle)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 12, 14), "Fish Tacos"),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 12, 17), "Taco Soup"));
        assertThat(preview.days().getFirst().dayIndex()).isEqualTo(1);
        assertThat(preview.days().getFirst().busyEvening()).isTrue();
        assertThat(preview.alreadyPlanned()).containsExactly(LocalDate.of(2026, 12, 15));
    }

    @Test
    void applyAddsDinnersAndSkipsDaysThatGotOneMeanwhile() {
        given(mealie.upsertMealSlot(any())).willReturn(null);
        given(mealie.upsertMealSlot(org.mockito.ArgumentMatchers.argThat(r -> r != null && r.dayIndex() == 3)))
                .willThrow(new ConflictException("This meal slot already has a planned meal."));

        AutoDraftApplyResult result = service.apply(WEEK, List.of(
                new AutoDraftApplyRequest.Day(1, TACOS), new AutoDraftApplyRequest.Day(3, SOUP)));

        assertThat(result.added()).containsExactly(1);
        assertThat(result.skipped()).containsExactly(3);
        ArgumentCaptor<UpsertMealSlotRequest> sent = ArgumentCaptor.forClass(UpsertMealSlotRequest.class);
        verify(mealie, times(2)).upsertMealSlot(sent.capture());
        UpsertMealSlotRequest first = sent.getAllValues().getFirst();
        assertThat(first.weekStartDate()).isEqualTo(WEEK);
        assertThat(first.mealType()).isEqualTo(MealType.DINNER);
        assertThat(first.primary().sourceType()).isEqualTo(MealEntrySourceType.RECIPE);
        assertThat(first.primary().recipeId()).isEqualTo(TACOS);
        // No collision mode: Mealie refuses a slot that has a meal, so nothing is overwritten.
        assertThat(first.collisionMode()).isNull();
    }

    @Test
    void isUnavailableWithoutAPlannerOrMealie() {
        given(planner.configured()).willReturn(false);
        assertThat(service.status().available()).isFalse();
        assertThatThrownBy(() -> service.preview(family, WEEK))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Auto-Draft unavailable");
        verifyNoInteractions(calendar);

        given(planner.configured()).willReturn(true);
        given(mealie.isEnabled()).willReturn(false);
        assertThat(service.status().available()).isFalse();
    }

    // ---- helpers -------------------------------------------------------------------------

    private JsonNode output(String text) {
        return json.readTree(text);
    }

    private static RecipeSummaryResponse recipe(UUID id, String title, String... tags) {
        return new RecipeSummaryResponse(id, title, null, false, List.of(tags), null, null);
    }

    /** A week's board with one dinner on {@code dinnerDay} (or none when it is -1). */
    private static MealBoardResponse board(LocalDate week, int dinnerDay, String dinner) {
        List<MealDayResponse> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            List<MealSlotResponse> slots = new ArrayList<>();
            if (i == dinnerDay) {
                MealSlotEntryResponse entry = new MealSlotEntryResponse(UUID.randomUUID(), MealSlotRole.PRIMARY,
                        MealEntrySourceType.QUICK, null, dinner, null, null, null, null, null);
                slots.add(new MealSlotResponse(UUID.randomUUID(), week, i, MealType.DINNER, entry, List.of(), null));
            }
            days.add(new MealDayResponse(week.plusDays(i), i, slots));
        }
        return new MealBoardResponse(week, days);
    }

    private static CalendarEventResponse event(String title, boolean allDay, String start, String end) {
        return new CalendarEventResponse(UUID.randomUUID(), null, null, null, null, null, null, null, false,
                List.of(), title, null, null, null, allDay, start, end, "America/Los_Angeles", List.of(),
                "confirmed", false);
    }
}
