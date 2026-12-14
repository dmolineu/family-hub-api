package com.familyhub.demo.autodraft;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A proposed week of dinners, not yet written anywhere.
 *
 * @param alreadyPlanned days that have a dinner and were left alone
 */
public record AutoDraftPreview(LocalDate weekStartDate, List<Day> days, List<LocalDate> alreadyPlanned) {
    /**
     * One proposed dinner.
     *
     * @param dayIndex    0 = the week's Sunday
     * @param busyEvening the family has something on that evening
     * @param reason      the model's one-line why
     */
    public record Day(LocalDate date, int dayIndex, boolean busyEvening, UUID recipeId, String recipeTitle,
                      String reason) {
    }
}
