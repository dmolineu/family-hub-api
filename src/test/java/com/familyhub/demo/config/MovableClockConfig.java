package com.familyhub.demo.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * A clock tests can move forward, for game time and its score window. Shared as one
 * top-level config so every test class importing it gets the same Spring context: a
 * nested copy per class made each its own context and connection pool, and the suite
 * ran out of test-database connections (2026-12-14).
 */
@TestConfiguration
public class MovableClockConfig {

    /** The moving clock, replacing the application's. */
    @Bean
    @Primary
    public MovableClock movableClock() {
        return new MovableClock();
    }

    /**
     * Starts at the real time; {@link #advance} moves it, {@link #reset} puts it back.
     * Whole microseconds, as Postgres keeps them: Linux clocks have nanoseconds, so a
     * time read back from the database would differ from the one sent (CI, 2026-12-14).
     */
    public static class MovableClock extends Clock {
        private Instant now = realNow();

        private static Instant realNow() {
            return Instant.now().truncatedTo(ChronoUnit.MICROS);
        }

        /** Back to the real time. */
        public void reset() {
            now = realNow();
        }

        /** Moves the clock forward. */
        public void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
