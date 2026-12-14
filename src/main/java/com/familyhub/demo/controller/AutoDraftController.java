package com.familyhub.demo.controller;

import com.familyhub.demo.autodraft.AutoDraftApplyRequest;
import com.familyhub.demo.autodraft.AutoDraftApplyResult;
import com.familyhub.demo.autodraft.AutoDraftPreview;
import com.familyhub.demo.autodraft.AutoDraftService;
import com.familyhub.demo.autodraft.AutoDraftStatus;
import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.model.Family;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Auto-Draft Week: a proposed week of dinners from the family's Mealie recipes, then the
 * kept ones written to Mealie's meal plan. Like the rest of meal planning, it needs no
 * parent PIN; applying never overwrites a dinner already planned.
 */
@RestController
@RequestMapping("/api/meals/auto-draft")
public class AutoDraftController {
    private final AutoDraftService autoDraftService;

    /** @param autoDraftService proposes and writes the week */
    public AutoDraftController(AutoDraftService autoDraftService) {
        this.autoDraftService = autoDraftService;
    }

    /** The week to propose: its Sunday. */
    public record PreviewRequest(@NotNull LocalDate weekStartDate) {
    }

    /** Whether Auto-Draft can run, and why not. */
    @GetMapping("/status")
    public ResponseEntity<ApiResponse<AutoDraftStatus>> status() {
        return ResponseEntity.ok(new ApiResponse<>(autoDraftService.status(), ""));
    }

    /** Proposes dinners for the week's open evenings; writes nothing. */
    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<AutoDraftPreview>> preview(@Valid @RequestBody PreviewRequest request,
                                                                 @AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(autoDraftService.preview(family, request.weekStartDate()), ""));
    }

    /** Writes the kept dinners, skipping days that have one by now. */
    @PostMapping("/apply")
    public ResponseEntity<ApiResponse<AutoDraftApplyResult>> apply(@Valid @RequestBody AutoDraftApplyRequest request) {
        AutoDraftApplyResult result = autoDraftService.apply(request.weekStartDate(), request.days());
        return ResponseEntity.ok(new ApiResponse<>(result,
                result.added().size() + " dinner" + (result.added().size() == 1 ? "" : "s") + " planned"));
    }
}
