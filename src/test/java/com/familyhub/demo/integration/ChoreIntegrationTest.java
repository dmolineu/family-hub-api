package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.model.ChorePeriodCompletion;
import com.familyhub.demo.model.ChoreTemplate;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.ChorePeriodCompletionRepository;
import com.familyhub.demo.security.WithMockFamily;
import jakarta.persistence.EntityManager;
import com.jayway.jsonpath.JsonPath;
import static org.hamcrest.Matchers.nullValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.familyhub.demo.TestDataFactory.FAMILY_ID;
import static com.familyhub.demo.TestDataFactory.MEMBER_ID;
import static com.familyhub.demo.TestDataFactory.OTHER_FAMILY_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ChoreIntegrationTest.FixedClockConfig.class})
@ActiveProfiles("test")
class ChoreIntegrationTest {
    private static final UUID OTHER_MEMBER_ID = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final UUID SECOND_MEMBER_ID = UUID.fromString("00000000-0000-0000-0000-000000000006");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private ChorePeriodCompletionRepository chorePeriodCompletionRepository;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM chore_period_completion");
        jdbcTemplate.update("DELETE FROM chore_template");
        jdbcTemplate.update("DELETE FROM family_member");
        // Other integration tests share this Testcontainer and can leave list items that
        // reference list_category via a NO ACTION composite FK (fk_shared_list_item_category).
        // The family cascade can't resolve that reference, so clear the items before wiping families.
        jdbcTemplate.update("DELETE FROM shared_list_item");
        jdbcTemplate.update("DELETE FROM family");

        jdbcTemplate.update(
                "INSERT INTO family (id, name, username, password_hash, timezone) VALUES (?, ?, ?, ?, ?)",
                FAMILY_ID,
                "Test Family",
                "testfamily",
                "$2a$10$dummyhashfortesting",
                "America/Los_Angeles"
        );

        jdbcTemplate.update(
                "INSERT INTO family_member (id, family_id, name, color, email) VALUES (?, ?, ?, ?, ?)",
                MEMBER_ID,
                FAMILY_ID,
                "Test Member",
                "CORAL",
                "member@test.com"
        );
    }

    @Test
    @WithMockFamily
    void recurringTemplate_roundTripsBoardCompletionUncompletionAndArchive() throws Exception {
        String location = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Brush teeth",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "DAILY",
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].title").value("Brush teeth"))
                .andExpect(jsonPath("$.data[0].cadence").value("DAILY"))
                .andExpect(jsonPath("$.data[0].archived").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String templateId = JsonPath.read(location, "$.data[0].id");

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timezone").value("America/Los_Angeles"))
                .andExpect(jsonPath("$.data.today.periodStartDate").value("2026-05-19"))
                .andExpect(jsonPath("$.data.today.summary.total").value(1))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].templateId").value(templateId))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].completed").value(false));

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(true));

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.summary.completed").value(1))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].completed").value(true));

        mockMvc.perform(delete("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(false));

        mockMvc.perform(patch("/api/chores/templates/{id}", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"archived": true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.archived").value(true));

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.summary.total").value(0));
    }

    @Test
    @WithMockFamily
    void activeFrom_afterCurrentPeriod_isExcludedFromBoard() throws Exception {
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Deep clean fridge",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "MONTHLY",
                                  "activeFrom": "2026-06-01"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thisMonth.summary.total").value(0));
    }

    @Test
    @WithMockFamily
    void activeFrom_laterWithinCurrentWeekAndMonth_staysHiddenUntilActivationDate() throws Exception {
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Take out trash",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "WEEKLY",
                                  "activeFrom": "2026-05-21"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Deep clean fridge",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "MONTHLY",
                                  "activeFrom": "2026-05-25"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thisWeek.summary.total").value(0))
                .andExpect(jsonPath("$.data.thisMonth.summary.total").value(0));
    }

    @Test
    @WithMockFamily
    void board_withPersistedInvalidTimezone_fallsBackToDefaultInsteadOf500() throws Exception {
        jdbcTemplate.update(
                "UPDATE family SET timezone = ? WHERE id = ?",
                "Mars/Olympus",
                FAMILY_ID
        );

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timezone").value("America/Los_Angeles"));
    }

    @Test
    @WithMockFamily
    void completionAndUncompletion_stalePeriod_returns400() throws Exception {
        String templateId = createDailyTemplate();

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-18"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore period is stale. Refresh and try again."));

        mockMvc.perform(delete("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-18"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore period is stale. Refresh and try again."));
    }

    @Test
    @WithMockFamily
    void completionAndUncompletion_inactiveTemplate_return400() throws Exception {
        String location = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Take out trash",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "WEEKLY",
                                  "activeFrom": "2026-05-21"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String templateId = JsonPath.read(location, "$.data[0].id");

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "THIS_WEEK", "periodStartDate": "2026-05-17"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore template is not active for the current period."));

        mockMvc.perform(delete("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "THIS_WEEK", "periodStartDate": "2026-05-17"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore template is not active for the current period."));
    }

    @Test
    @WithMockFamily
    void completionAndUncompletion_archivedTemplate_return400() throws Exception {
        String templateId = createDailyTemplate();

        mockMvc.perform(patch("/api/chores/templates/{id}", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"archived": true}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore template is not active for the current period."));

        mockMvc.perform(delete("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chore template is not active for the current period."));
    }

    @Test
    @WithMockFamily
    void duplicateCompletionPut_isIdempotentAndKeepsSingleCompletionRow() throws Exception {
        String templateId = createDailyTemplate();

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(true));

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(true));

        assertThat(chorePeriodCompletionCount()).isEqualTo(1);
    }

    @Test
    @WithMockFamily
    void concurrentCompletionPut_whenBothRequestsSeeNoExistingRow_isIdempotent() throws Exception {
        String templateId = createDailyTemplate();
        LocalDate periodStart = LocalDate.of(2026, 5, 19);
        CyclicBarrier bothRequestsSawMissingCompletion = new CyclicBarrier(2);
        AtomicInteger gatedEmptyLookups = new AtomicInteger();

        doAnswer(invocation -> {
            ChoreTemplate template = invocation.getArgument(0);
            Optional<ChorePeriodCompletion> result = entityManager.createQuery("""
                            select c
                            from ChorePeriodCompletion c
                            where c.choreTemplate = :template
                              and c.periodStartDate = :periodStart
                              and c.periodEndDate = :periodEnd
                            """, ChorePeriodCompletion.class)
                    .setParameter("template", template)
                    .setParameter("periodStart", periodStart)
                    .setParameter("periodEnd", periodStart)
                    .setMaxResults(1)
                    .getResultList()
                    .stream()
                    .findFirst();

            if (result.isEmpty() && gatedEmptyLookups.getAndIncrement() < 2) {
                bothRequestsSawMissingCompletion.await(5, TimeUnit.SECONDS);
            }

            return result;
        }).when(chorePeriodCompletionRepository).findByChoreTemplateAndPeriodStartDateAndPeriodEndDate(
                any(ChoreTemplate.class),
                eq(periodStart),
                eq(periodStart)
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startTogether = new CountDownLatch(1);
        try {
            List<Future<Integer>> responses = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                responses.add(executor.submit(() -> {
                    startTogether.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                                    .with(testFamilyAuthentication())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                            """))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }

            startTogether.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> response : responses) {
                statuses.add(response.get(10, TimeUnit.SECONDS));
            }

            assertThat(statuses).containsOnly(200);
            assertThat(chorePeriodCompletionCount()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @WithMockFamily
    void createTemplate_assigneeFromDifferentFamily_returns403ThroughRealStack() throws Exception {
        insertOtherFamilyAndMember();

        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Should be rejected",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000005"],
                                  "cadence": "DAILY",
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Unauthorized"));

        assertThat(choreTemplateCount()).isZero();
    }

    @Test
    @WithMockFamily
    void deleteFamilyMember_withActiveRecurringTemplate_returns400() throws Exception {
        createDailyTemplate();

        mockMvc.perform(delete("/api/family/members/{id}", MEMBER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Reassign or archive this member's recurring chores before deleting them."));
    }

    private String createDailyTemplate() throws Exception {
        String location = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Brush teeth",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "DAILY",
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return JsonPath.read(location, "$.data[0].id");
    }

    @Test
    @WithMockFamily
    void unassignedTemplate_showsUnderAnyoneAndCreditsWhoeverCompletesIt() throws Exception {
        String body = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Feed the dog",
                                  "assignedToMemberIds": [],
                                  "cadence": "DAILY",
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].assignedToMemberId").value(nullValue()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String templateId = JsonPath.read(body, "$.data[0].id");

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.summary.total").value(1))
                .andExpect(jsonPath("$.data.today.assignees[0].member").value(nullValue()))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].templateId").value(templateId));

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose who completed this chore."));

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19",
                                 "completedByMemberId": "00000000-0000-0000-0000-000000000002"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(true))
                .andExpect(jsonPath("$.data.item.completedByMemberId").value(MEMBER_ID.toString()));

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].completedByMemberId").value(MEMBER_ID.toString()));
    }

    @Test
    @WithMockFamily
    void weeklyOnSpecificDays_roundTripsThroughTheApi() throws Exception {
        // The fixed clock is Tuesday 2026-05-19 in Los Angeles.
        String body = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Take out bins",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "WEEKLY",
                                  "daysOfWeek": ["THURSDAY", "TUESDAY"],
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].daysOfWeek[0]").value("TUESDAY"))
                .andExpect(jsonPath("$.data[0].daysOfWeek[1]").value("THURSDAY"))
                .andReturn().getResponse().getContentAsString();
        String templateId = JsonPath.read(body, "$.data[0].id");

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.summary.total").value(1))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].templateId").value(templateId))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].daysOfWeek.length()").value(2))
                .andExpect(jsonPath("$.data.thisWeek.summary.total").value(0));

        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.periodEndDate").value("2026-05-19"))
                .andExpect(jsonPath("$.data.item.completed").value(true));

        mockMvc.perform(patch("/api/chores/templates/{id}", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"daysOfWeek": []}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.daysOfWeek.length()").value(0));
    }

    @Test
    @WithMockFamily
    void afterDone_restsForItsGapAndCarriesItsTimeAndIcon() throws Exception {
        // The fixed clock is Tuesday 2026-05-19 in Los Angeles.
        String body = mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Shower",
                                  "assignedToMemberIds": ["00000000-0000-0000-0000-000000000002"],
                                  "cadence": "AFTER_DONE",
                                  "repeatEveryDays": 3,
                                  "timeOfDay": "20:00",
                                  "icon": "🛁",
                                  "activeFrom": "2026-05-01",
                                  "points": 1
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].cadence").value("AFTER_DONE"))
                .andExpect(jsonPath("$.data[0].repeatEveryDays").value(3))
                .andExpect(jsonPath("$.data[0].timeOfDay").value("20:00"))
                .andExpect(jsonPath("$.data[0].icon").value("🛁"))
                .andReturn().getResponse().getContentAsString();
        String templateId = JsonPath.read(body, "$.data[0].id");

        // Never done: due today, with its time and icon on the board.
        mockMvc.perform(get("/api/chores/board"))
                .andExpect(jsonPath("$.data.today.summary.total").value(1))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].timeOfDay").value("20:00"))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].icon").value("🛁"))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].repeatEveryDays").value(3));

        // Done on Sunday the 17th: resting until Wednesday the 20th, and can't be ticked.
        jdbcTemplate.update("""
                INSERT INTO chore_period_completion
                    (chore_template_id, period_start_date, period_end_date, completed_at, status, points_awarded)
                VALUES (?::uuid, DATE '2026-05-17', DATE '2026-05-17', TIMESTAMP '2026-05-17 19:00', 'APPROVED', 1)
                """, templateId);
        mockMvc.perform(get("/api/chores/board"))
                .andExpect(jsonPath("$.data.today.summary.total").value(0));
        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isBadRequest());

        // Done on Saturday the 16th instead: due again today; ticking it keeps it on today's board.
        jdbcTemplate.update("UPDATE chore_period_completion SET period_start_date = DATE '2026-05-16', "
                + "period_end_date = DATE '2026-05-16' WHERE chore_template_id = ?::uuid", templateId);
        mockMvc.perform(put("/api/chores/templates/{id}/current-period-completion", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scope": "TODAY", "periodStartDate": "2026-05-19"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.completed").value(true));
        mockMvc.perform(get("/api/chores/board"))
                .andExpect(jsonPath("$.data.today.summary.total").value(1))
                .andExpect(jsonPath("$.data.today.summary.completed").value(1));

        // Clearing the time and the icon; moving to DAILY drops the gap.
        mockMvc.perform(patch("/api/chores/templates/{id}", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clearTimeOfDay": true, "icon": "", "cadence": "DAILY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timeOfDay").doesNotExist())
                .andExpect(jsonPath("$.data.icon").doesNotExist())
                .andExpect(jsonPath("$.data.repeatEveryDays").doesNotExist());
    }

    @Test
    @WithMockFamily
    void backup_carriesRepeatAfterDoneTimeAndIcon() throws Exception {
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Vacuum", "cadence": "AFTER_DONE", "repeatEveryDays": 3, "timeOfDay": "07:30",
                                 "icon": "🧹", "activeFrom": "2026-05-01", "points": 1}
                                """))
                .andExpect(status().isCreated());

        String backup = mockMvc.perform(get("/api/backup"))
                .andExpect(jsonPath("$.chores[0].repeatEveryDays").value(3))
                .andExpect(jsonPath("$.chores[0].timeOfDay").value("07:30"))
                .andExpect(jsonPath("$.chores[0].icon").value("🧹"))
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(post("/api/backup/restore")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(backup))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/chores/board"))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].title").value("Vacuum"))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].repeatEveryDays").value(3))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].timeOfDay").value("07:30"))
                .andExpect(jsonPath("$.data.today.assignees[0].chores[0].icon").value("🧹"));
    }

    @Test
    @WithMockFamily
    void everyNDaysAndOnce_areStoredAndShownAsTodayChores() throws Exception {
        // A gap of 1 is due every day, so this holds whatever day the test runs on.
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Trash", "cadence": "EVERY_N_DAYS", "repeatEveryDays": 1,
                                 "activeFrom": "2026-05-01", "points": 1}
                                """))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Garage", "cadence": "ONCE", "activeFrom": "2026-05-01", "points": 20}
                                """))
                .andExpect(status().isCreated());
        // ONCE with a gap breaks the table's check as well as the service's.
        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Bad", "cadence": "ONCE", "repeatEveryDays": 2, "activeFrom": "2026-05-01"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/chores/board"))
                .andExpect(jsonPath("$.data.today.summary.total").value(2));
    }

    @Test
    @WithMockFamily
    void createTemplates_forTwoMembers_createsOneTemplateEach() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO family_member (id, family_id, name, color, email) VALUES (?, ?, ?, ?, ?)",
                SECOND_MEMBER_ID, FAMILY_ID, "Second Member", "TEAL", "second@test.com"
        );

        mockMvc.perform(post("/api/chores/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Set the table",
                                  "assignedToMemberIds": [
                                    "00000000-0000-0000-0000-000000000002",
                                    "00000000-0000-0000-0000-000000000006"
                                  ],
                                  "cadence": "DAILY",
                                  "activeFrom": "2026-05-19"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].assignedToMemberId").value(MEMBER_ID.toString()))
                .andExpect(jsonPath("$.data[1].assignedToMemberId").value(SECOND_MEMBER_ID.toString()));

        assertThat(choreTemplateCount()).isEqualTo(2);
        mockMvc.perform(get("/api/chores/board"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today.summary.total").value(2))
                .andExpect(jsonPath("$.data.today.assignees.length()").value(2));
    }

    private void insertOtherFamilyAndMember() {
        jdbcTemplate.update(
                "INSERT INTO family (id, name, username, password_hash, timezone) VALUES (?, ?, ?, ?, ?)",
                OTHER_FAMILY_ID,
                "Other Family",
                "otherfamily",
                "$2a$10$dummyhashfortesting",
                "America/Los_Angeles"
        );

        jdbcTemplate.update(
                "INSERT INTO family_member (id, family_id, name, color, email) VALUES (?, ?, ?, ?, ?)",
                OTHER_MEMBER_ID,
                OTHER_FAMILY_ID,
                "Other Member",
                "TEAL",
                "other@test.com"
        );
    }

    private int choreTemplateCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM chore_template", Integer.class);
        return count == null ? 0 : count;
    }

    private int chorePeriodCompletionCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM chore_period_completion", Integer.class);
        return count == null ? 0 : count;
    }

    private RequestPostProcessor testFamilyAuthentication() {
        Family family = new Family();
        family.setId(FAMILY_ID);
        family.setUsername("testfamily");
        family.setName("Test Family");
        family.setPasswordHash("$2a$10$dummyhashfortesting");

        return authentication(new UsernamePasswordAuthenticationToken(
                family,
                null,
                Collections.emptyList()
        ));
    }

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-05-19T16:00:00Z"), ZoneOffset.UTC);
        }
    }
}
