package com.familyhub.demo.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The built-in decks the user picked (2026-12-13), complete and without duplicates. */
class FlashcardStarterDecksTest {

    private static int size(String key) {
        return FlashcardStarterDecks.find(key).orElseThrow().cards().size();
    }

    @Test
    void offersTheChosenDecks() {
        List<String> keys = FlashcardStarterDecks.all().stream().map(FlashcardStarterDecks.Starter::key).toList();
        assertThat(keys).containsExactly("multiplication", "addition", "subtraction",
                "dolch-pre-primer", "dolch-primer", "dolch-first", "dolch-second", "dolch-third", "us-capitals");
    }

    @Test
    void decksHaveTheirFullSets() {
        assertThat(size("multiplication")).isEqualTo(144);   // 1x1 to 12x12
        assertThat(size("addition")).isEqualTo(121);         // 0+0 to 10+10
        assertThat(size("subtraction")).isEqualTo(121);      // their inverses, answers 0 to 10
        assertThat(size("dolch-pre-primer")).isEqualTo(40);
        assertThat(size("dolch-primer")).isEqualTo(52);
        assertThat(size("dolch-first")).isEqualTo(41);
        assertThat(size("dolch-second")).isEqualTo(46);
        assertThat(size("dolch-third")).isEqualTo(41);
        assertThat(size("us-capitals")).isEqualTo(50);
    }

    @Test
    void noDeckRepeatsACard() {
        for (FlashcardStarterDecks.Starter starter : FlashcardStarterDecks.all()) {
            List<String> fronts = starter.cards().stream().map(FlashcardStarterDecks.Card::front).toList();
            assertThat(new HashSet<>(fronts)).as(starter.key()).hasSameSizeAs(fronts);
        }
    }

    @Test
    void answersAreRight() {
        assertThat(FlashcardStarterDecks.find("multiplication").orElseThrow().cards())
                .contains(new FlashcardStarterDecks.Card("7 × 8", "56"));
        assertThat(FlashcardStarterDecks.find("subtraction").orElseThrow().cards())
                .contains(new FlashcardStarterDecks.Card("13 − 6", "7"));
        assertThat(FlashcardStarterDecks.find("us-capitals").orElseThrow().cards())
                .contains(new FlashcardStarterDecks.Card("Nebraska", "Lincoln"),
                        new FlashcardStarterDecks.Card("California", "Sacramento"));
    }
}
