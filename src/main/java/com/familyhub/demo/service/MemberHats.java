package com.familyhub.demo.service;

import java.util.Set;

/**
 * The hats a member can wear over their picture. The web app draws each one; a hat
 * not listed here is refused, so a typo never reaches a screen that can't draw it.
 */
public final class MemberHats {

    /** Every hat the app draws, by the name stored on the member. */
    public static final Set<String> ALL =
            Set.of("party", "crown", "santa", "witch", "bunny", "beanie", "cowboy", "pirate");

    private MemberHats() {}

    /** True for null (no hat) or one of {@link #ALL}. */
    public static boolean isKnown(String hat) {
        return hat == null || ALL.contains(hat);
    }
}
