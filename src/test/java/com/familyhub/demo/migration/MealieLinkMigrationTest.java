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

import static org.assertj.core.api.Assertions.assertThat;

/** V53 lets a planned meal point at a Mealie recipe by its slug; existing meals have none. */
class MealieLinkMigrationTest {

    @SuppressWarnings("resource")
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @BeforeAll
    static void startContainer() {
        postgres.start();
    }

    @AfterAll
    static void stopContainer() {
        postgres.stop();
    }

    @Test
    void addsANullableMealieSlugToMealEntries() throws SQLException {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas("mealie_link").defaultSchema("mealie_link").createSchemas(true)
                .target("53").load().migrate();

        try (Connection conn = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             ResultSet rs = conn.createStatement().executeQuery(
                     "SELECT is_nullable, character_maximum_length FROM information_schema.columns "
                             + "WHERE table_schema = 'mealie_link' AND table_name = 'meal_slot_entry' "
                             + "AND column_name = 'mealie_slug'")) {
            assertThat(rs.next()).as("mealie_slug column").isTrue();
            assertThat(rs.getString("is_nullable")).isEqualTo("YES");
            assertThat(rs.getInt("character_maximum_length")).isEqualTo(200);
        }
    }
}
