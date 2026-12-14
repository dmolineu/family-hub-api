package com.familyhub.demo.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** The flashcards' spaced-repetition scheduler (FSRS-4.5 default weights, 90% retention). */
class FsrsSchedulerTest {

    private final FsrsScheduler fsrs = new FsrsScheduler();

    @Test
    void aNewCardAnsweredGoodComesBackInAFewDays() {
        FsrsScheduler.Outcome good = fsrs.review(null, FsrsScheduler.Rating.GOOD, 0);
        assertThat(good.interval()).isBetween(Duration.ofDays(3), Duration.ofDays(5));
        assertThat(good.state().reps()).isEqualTo(1);
        assertThat(good.state().lapses()).isZero();
    }

    @Test
    void againBringsTheCardBackInAMinuteAndCountsALapseOnlyForAKnownCard() {
        FsrsScheduler.Outcome first = fsrs.review(null, FsrsScheduler.Rating.AGAIN, 0);
        assertThat(first.interval()).isEqualTo(Duration.ofMinutes(1));
        assertThat(first.state().lapses()).isZero();

        FsrsScheduler.Outcome known = fsrs.review(null, FsrsScheduler.Rating.GOOD, 0);
        FsrsScheduler.Outcome forgot = fsrs.review(known.state(), FsrsScheduler.Rating.AGAIN, 4);
        assertThat(forgot.interval()).isEqualTo(Duration.ofMinutes(1));
        assertThat(forgot.state().lapses()).isEqualTo(1);
        assertThat(forgot.state().stability()).isLessThan(known.state().stability());
    }

    @Test
    void easierAnswersWaitLonger() {
        Duration hard = fsrs.review(null, FsrsScheduler.Rating.HARD, 0).interval();
        Duration good = fsrs.review(null, FsrsScheduler.Rating.GOOD, 0).interval();
        Duration easy = fsrs.review(null, FsrsScheduler.Rating.EASY, 0).interval();
        assertThat(hard).isLessThan(good);
        assertThat(good).isLessThan(easy);
    }

    @Test
    void aCardRememberedOnTimeWaitsLongerEachTime() {
        FsrsScheduler.Outcome step = fsrs.review(null, FsrsScheduler.Rating.GOOD, 0);
        Duration previous = step.interval();
        for (int i = 0; i < 4; i++) {
            step = fsrs.review(step.state(), FsrsScheduler.Rating.GOOD, previous.toDays());
            assertThat(step.interval()).isGreaterThan(previous);
            previous = step.interval();
        }
    }

    @Test
    void difficultyStaysBetweenOneAndTen() {
        FsrsScheduler.Outcome step = fsrs.review(null, FsrsScheduler.Rating.AGAIN, 0);
        for (int i = 0; i < 20; i++) {
            step = fsrs.review(step.state(), FsrsScheduler.Rating.AGAIN, 0);
        }
        assertThat(step.state().difficulty()).isBetween(1.0, 10.0);
        step = fsrs.review(null, FsrsScheduler.Rating.EASY, 0);
        for (int i = 0; i < 20; i++) {
            step = fsrs.review(step.state(), FsrsScheduler.Rating.EASY, 1);
        }
        assertThat(step.state().difficulty()).isBetween(1.0, 10.0);
    }
}
