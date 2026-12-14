package com.familyhub.demo.autodraft;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The dinners a parent kept from a preview, to write to Mealie's meal plan. */
public record AutoDraftApplyRequest(@NotNull LocalDate weekStartDate, @NotNull List<@Valid Day> days) {
    /** One dinner: a day of the week (0 = Sunday) and a Mealie recipe. */
    public record Day(@NotNull @Min(0) @Max(6) Integer dayIndex, @NotNull UUID recipeId) {
    }
}
