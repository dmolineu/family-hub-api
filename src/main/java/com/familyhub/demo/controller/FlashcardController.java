package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.FlashcardDtos.CardRequest;
import com.familyhub.demo.dto.FlashcardDtos.CardResponse;
import com.familyhub.demo.dto.FlashcardDtos.DeckCreateRequest;
import com.familyhub.demo.dto.FlashcardDtos.DeckResponse;
import com.familyhub.demo.dto.FlashcardDtos.DeckUpdateRequest;
import com.familyhub.demo.dto.FlashcardDtos.ReviewRequest;
import com.familyhub.demo.dto.FlashcardDtos.ReviewResponse;
import com.familyhub.demo.dto.FlashcardDtos.StarterRequest;
import com.familyhub.demo.dto.FlashcardDtos.StarterResponse;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.FlashcardService;
import com.familyhub.demo.service.ParentPinService;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Flashcards inside Learn: decks (parents change them), practice and answers. */
@RestController
@RequestMapping("/api/learn/flashcards")
@RequiredArgsConstructor
public class FlashcardController {

    private final FlashcardService flashcardService;

    /** The starter decks a parent can add. */
    @GetMapping("/starters")
    public ResponseEntity<ApiResponse<List<StarterResponse>>> starters() {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.starters(), ""));
    }

    /** The family's decks; with memberId, only theirs, with their counts for today. */
    @GetMapping("/decks")
    public ResponseEntity<ApiResponse<List<DeckResponse>>> decks(
            @AuthenticationPrincipal Family family, @RequestParam(required = false) UUID memberId) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.decks(family, memberId), ""));
    }

    /** Adds a starter deck (parent unlock). */
    @PostMapping("/decks/starter")
    public ResponseEntity<ApiResponse<DeckResponse>> addStarter(
            @Valid @RequestBody StarterRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(
                flashcardService.addStarter(family, request.key(), request.memberId(), parentPass), "Deck added"));
    }

    /** Makes a deck (parent unlock). */
    @PostMapping("/decks")
    public ResponseEntity<ApiResponse<DeckResponse>> create(
            @Valid @RequestBody DeckCreateRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(flashcardService.create(family, request, parentPass), "Deck added"));
    }

    /** Changes a deck's details (parent unlock). */
    @PutMapping("/decks/{id}")
    public ResponseEntity<ApiResponse<DeckResponse>> update(
            @PathVariable UUID id, @Valid @RequestBody DeckUpdateRequest request,
            @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.update(family, id, request, parentPass),
                "Deck saved"));
    }

    /** Removes a deck (parent unlock). */
    @DeleteMapping("/decks/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID id, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        flashcardService.delete(family, id, parentPass);
        return ResponseEntity.noContent().build();
    }

    /** A deck's cards. */
    @GetMapping("/decks/{id}/cards")
    public ResponseEntity<ApiResponse<List<CardResponse>>> cards(
            @PathVariable UUID id, @AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.cards(family, id), ""));
    }

    /** Adds a card (parent unlock). */
    @PostMapping("/decks/{id}/cards")
    public ResponseEntity<ApiResponse<CardResponse>> addCard(
            @PathVariable UUID id, @Valid @RequestBody CardRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(flashcardService.addCard(family, id, request, parentPass), "Card added"));
    }

    /** What a member practises next in a deck. */
    @GetMapping("/decks/{id}/queue")
    public ResponseEntity<ApiResponse<List<CardResponse>>> queue(
            @PathVariable UUID id, @RequestParam UUID memberId, @AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.queue(family, id, memberId), ""));
    }

    /** Changes a card (parent unlock). */
    @PutMapping("/cards/{id}")
    public ResponseEntity<ApiResponse<CardResponse>> updateCard(
            @PathVariable UUID id, @Valid @RequestBody CardRequest request, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.updateCard(family, id, request, parentPass),
                "Card saved"));
    }

    /** Removes a card (parent unlock). */
    @DeleteMapping("/cards/{id}")
    public ResponseEntity<Void> deleteCard(
            @PathVariable UUID id, @AuthenticationPrincipal Family family,
            @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER, required = false) String parentPass) {
        flashcardService.deleteCard(family, id, parentPass);
        return ResponseEntity.noContent().build();
    }

    /** Records an answer; may award the deck's points for today. */
    @PostMapping("/cards/{id}/review")
    public ResponseEntity<ApiResponse<ReviewResponse>> review(
            @PathVariable UUID id, @Valid @RequestBody ReviewRequest request, @AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(flashcardService.review(family, id, request), ""));
    }
}
