package com.familyhub.demo.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V52 drops the pre-Phase 4 calendar table. Phase 4 made Google Calendar the source of
 * truth; the family's own events waited in {@code calendar_event} only until the backfill
 * copied them to Google (live: 49 of 49 copied on 2026-11-22). The inbox's link to that
 * table goes with it, while its link by Google's ids, which replaced it, stays.
 */
class LegacyCalendarDropMigrationTest {

    @SuppressWarnings("resource")
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine");

    @BeforeAll
    static void startContainer() {
        postgres.start();
    }

    @AfterAll
    static void stopContainer() {
        postgres.stop();
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas("drop_legacy")
                .defaultSchema("drop_legacy")
                .createSchemas(true)
                .target(target)
                .load();
    }

    private Connection connect() throws SQLException {
        Connection conn = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        conn.createStatement().execute("SET search_path TO drop_legacy");
        return conn;
    }

    private static String insert(Connection conn, String sql) throws SQLException {
        String id = UUID.randomUUID().toString();
        conn.createStatement().execute(sql.replace("$id", id));
        return id;
    }

    private static boolean exists(Connection conn, String sql) throws SQLException {
        try (ResultSet rs = conn.createStatement().executeQuery(sql)) {
            return rs.next();
        }
    }

    @Test
    void dropsTheOldCalendarTableAndKeepsTheInboxLinkByGoogleIds() throws SQLException {
        flyway("51").migrate();
        String importId;
        try (Connection conn = connect()) {
            String family = insert(conn, "INSERT INTO family (id, name, username, password_hash, timezone) "
                    + "VALUES ('$id', 'Family', 'dropper', 'hash', 'America/Los_Angeles')");
            String member = insert(conn, "INSERT INTO family_member (id, family_id, name, color) "
                    + "VALUES ('$id', '" + family + "', 'Maya', 'CORAL')");
            String event = insert(conn, "INSERT INTO calendar_event "
                    + "(id, title, start_time, end_time, date, member_id, family_id, copied_at, "
                    + "copied_google_event_id) VALUES ('$id', 'Class', '16:00', '17:00', '2026-11-06', '"
                    + member + "', '" + family + "', now(), 'g-class')");
            String message = insert(conn, "INSERT INTO inbox_message "
                    + "(id, family_id, message_id, outcome, processed_at) VALUES ('$id', '" + family
                    + "', '<flyer@example.com>', 'EVENTS', now())");
            importId = insert(conn, "INSERT INTO inbox_import "
                    + "(id, family_id, message_id, kind, status, title, calendar_event_id, google_event_id, "
                    + "created_at) VALUES ('$id', '" + family + "', '" + message + "', 'EVENT', 'ADDED', "
                    + "'Class', '" + event + "', 'g-class', now())");
        }

        flyway("latest").migrate();

        try (Connection conn = connect()) {
            assertThat(exists(conn, "SELECT 1 FROM information_schema.tables "
                    + "WHERE table_schema = 'drop_legacy' AND table_name = 'calendar_event'"))
                    .as("calendar_event is dropped").isFalse();
            assertThat(exists(conn, "SELECT 1 FROM information_schema.columns WHERE table_schema = 'drop_legacy' "
                    + "AND table_name = 'inbox_import' AND column_name = 'calendar_event_id'"))
                    .as("inbox_import.calendar_event_id is dropped").isFalse();
            assertThat(exists(conn, "SELECT 1 FROM inbox_import WHERE id = '" + importId
                    + "' AND google_event_id = 'g-class'"))
                    .as("the inbox row and its Google link stay").isTrue();
        }
    }
}
