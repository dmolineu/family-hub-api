package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.BirthdayContactRequest;
import com.familyhub.demo.dto.BirthdayContactResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.BirthdayContactService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Relatives and friends kept for their birthdays; anyone in the family may change them. */
@RestController
@RequestMapping("/api/birthday-contacts")
@RequiredArgsConstructor
public class BirthdayContactController {
    private final BirthdayContactService birthdayContactService;

    /** The family's contacts, A to Z. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<BirthdayContactResponse>>> list(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(birthdayContactService.list(family), ""));
    }

    /** Adds a contact. */
    @PostMapping
    public ResponseEntity<ApiResponse<BirthdayContactResponse>> add(
            @Valid @RequestBody BirthdayContactRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(birthdayContactService.add(family, request), "Birthday added"));
    }

    /** Changes a contact. */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BirthdayContactResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody BirthdayContactRequest request,
            @AuthenticationPrincipal Family family
    ) {
        return ResponseEntity.ok(new ApiResponse<>(birthdayContactService.update(family, id, request), "Birthday saved"));
    }

    /** Removes a contact. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remove(@PathVariable UUID id, @AuthenticationPrincipal Family family) {
        birthdayContactService.remove(family, id);
        return ResponseEntity.noContent().build();
    }
}
