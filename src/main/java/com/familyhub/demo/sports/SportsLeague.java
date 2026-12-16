package com.familyhub.demo.sports;

import java.time.LocalDate;
import java.time.Month;

/** The leagues a family can follow teams in. Men's college sports only, by the family's choice. */
public enum SportsLeague {
    NFL("NFL", Month.AUGUST),
    MLB("MLB", Month.MARCH),
    COLLEGE_FOOTBALL("College football", Month.AUGUST),
    MENS_COLLEGE_BASKETBALL("Men's college basketball", Month.OCTOBER),
    NBA("NBA", Month.OCTOBER);

    private final String displayName;
    /** The month no counted game comes before. */
    private final Month firstMonth;

    SportsLeague(String displayName, Month firstMonth) {
        this.displayName = displayName;
        this.firstMonth = firstMonth;
    }

    /**
     * A day before the first game of the season under way, or of the last one when the
     * league is between seasons.
     */
    public LocalDate seasonStart(LocalDate today) {
        LocalDate thisYears = LocalDate.of(today.getYear(), firstMonth, 1);
        return today.isBefore(thisYears) ? thisYears.minusYears(1) : thisYears;
    }

    /** How the league is named to the family. */
    public String displayName() {
        return displayName;
    }
}
