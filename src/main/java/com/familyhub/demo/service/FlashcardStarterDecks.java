package com.familyhub.demo.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The built-in flashcard decks a parent can add with one tap (chosen by the user,
 * 2026-12-13): times tables, addition and subtraction to 20, the Dolch sight words by
 * grade, and US states and capitals. Each becomes an ordinary deck the parent may edit.
 */
public final class FlashcardStarterDecks {

    /** One card: the question side and the answer side. */
    public record Card(String front, String back) {}

    /** A starter deck as offered: its key, title, subject and cards. */
    public record Starter(String key, String title, String subject, List<Card> cards) {}

    private static final List<Starter> ALL = List.of(
            new Starter("multiplication", "Times tables 1–12", "Math", multiplication()),
            new Starter("addition", "Addition to 20", "Math", addition()),
            new Starter("subtraction", "Subtraction to 20", "Math", subtraction()),
            sightWords("dolch-pre-primer", "Sight words: pre-K", """
                    a and away big blue can come down find for funny go help here I in is it jump
                    little look make me my not one play red run said see the three to two up we
                    where yellow you"""),
            sightWords("dolch-primer", "Sight words: kindergarten", """
                    all am are at ate be black brown but came did do eat four get good have he into
                    like must new no now on our out please pretty ran ride saw say she so soon that
                    there they this too under want was well went what white who will with yes"""),
            sightWords("dolch-first", "Sight words: 1st grade", """
                    after again an any as ask by could every fly from give going had has her him his
                    how just know let live may of old once open over put round some stop take thank
                    them then think walk were when"""),
            sightWords("dolch-second", "Sight words: 2nd grade", """
                    always around because been before best both buy call cold does don't fast first
                    five found gave goes green its made many off or pull read right sing sit sleep
                    tell their these those upon us use very wash which why wish work would write
                    your"""),
            sightWords("dolch-third", "Sight words: 3rd grade", """
                    about better bring carry clean cut done draw drink eight fall far full got grow
                    hold hot hurt if keep kind laugh light long much myself never only own pick
                    seven shall show six small start ten today together try warm"""),
            new Starter("us-capitals", "US states & capitals", "Geography", capitals()));

    private FlashcardStarterDecks() {
    }

    /** @return every starter deck, in the order the Learn screen offers them */
    public static List<Starter> all() {
        return ALL;
    }

    /**
     * @param key a starter's key, such as {@code us-capitals}
     * @return that starter, or empty for an unknown key
     */
    public static Optional<Starter> find(String key) {
        return ALL.stream().filter(s -> s.key().equals(key)).findFirst();
    }

    private static List<Card> multiplication() {
        List<Card> cards = new ArrayList<>();
        for (int a = 1; a <= 12; a++) {
            for (int b = 1; b <= 12; b++) {
                cards.add(new Card(a + " × " + b, String.valueOf(a * b)));
            }
        }
        return List.copyOf(cards);
    }

    private static List<Card> addition() {
        List<Card> cards = new ArrayList<>();
        for (int a = 0; a <= 10; a++) {
            for (int b = 0; b <= 10; b++) {
                cards.add(new Card(a + " + " + b, String.valueOf(a + b)));
            }
        }
        return List.copyOf(cards);
    }

    /** The inverses of the addition facts: (a + b) − b = a. */
    private static List<Card> subtraction() {
        List<Card> cards = new ArrayList<>();
        for (int a = 0; a <= 10; a++) {
            for (int b = 0; b <= 10; b++) {
                cards.add(new Card((a + b) + " − " + b, String.valueOf(a)));
            }
        }
        return List.copyOf(cards);
    }

    /** A sight word is read aloud; the back repeats it so the child can check. */
    private static Starter sightWords(String key, String title, String words) {
        List<Card> cards = Arrays.stream(words.trim().split("\\s+"))
                .map(w -> new Card(w, w))
                .toList();
        return new Starter(key, title, "Reading", cards);
    }

    private static List<Card> capitals() {
        String[][] pairs = {
                {"Alabama", "Montgomery"}, {"Alaska", "Juneau"}, {"Arizona", "Phoenix"},
                {"Arkansas", "Little Rock"}, {"California", "Sacramento"}, {"Colorado", "Denver"},
                {"Connecticut", "Hartford"}, {"Delaware", "Dover"}, {"Florida", "Tallahassee"},
                {"Georgia", "Atlanta"}, {"Hawaii", "Honolulu"}, {"Idaho", "Boise"},
                {"Illinois", "Springfield"}, {"Indiana", "Indianapolis"}, {"Iowa", "Des Moines"},
                {"Kansas", "Topeka"}, {"Kentucky", "Frankfort"}, {"Louisiana", "Baton Rouge"},
                {"Maine", "Augusta"}, {"Maryland", "Annapolis"}, {"Massachusetts", "Boston"},
                {"Michigan", "Lansing"}, {"Minnesota", "Saint Paul"}, {"Mississippi", "Jackson"},
                {"Missouri", "Jefferson City"}, {"Montana", "Helena"}, {"Nebraska", "Lincoln"},
                {"Nevada", "Carson City"}, {"New Hampshire", "Concord"}, {"New Jersey", "Trenton"},
                {"New Mexico", "Santa Fe"}, {"New York", "Albany"}, {"North Carolina", "Raleigh"},
                {"North Dakota", "Bismarck"}, {"Ohio", "Columbus"}, {"Oklahoma", "Oklahoma City"},
                {"Oregon", "Salem"}, {"Pennsylvania", "Harrisburg"}, {"Rhode Island", "Providence"},
                {"South Carolina", "Columbia"}, {"South Dakota", "Pierre"}, {"Tennessee", "Nashville"},
                {"Texas", "Austin"}, {"Utah", "Salt Lake City"}, {"Vermont", "Montpelier"},
                {"Virginia", "Richmond"}, {"Washington", "Olympia"}, {"West Virginia", "Charleston"},
                {"Wisconsin", "Madison"}, {"Wyoming", "Cheyenne"}};
        return Arrays.stream(pairs).map(p -> new Card(p[0], p[1])).toList();
    }
}
