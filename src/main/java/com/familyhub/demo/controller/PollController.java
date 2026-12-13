package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.FamilyPoll;
import com.familyhub.demo.model.FamilyPollVote;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.FamilyPollRepository;
import com.familyhub.demo.repository.FamilyPollVoteRepository;
import com.familyhub.demo.service.FamilyEventBus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 1-tap wall avatar polls ("Pizza or Tacos?", "Movie Night pick"). */
@RestController
@RequestMapping("/api/polls")
@RequiredArgsConstructor
public class PollController {
    private final FamilyPollRepository pollRepository;
    private final FamilyPollVoteRepository voteRepository;
    private final FamilyMemberRepository memberRepository;
    private final FamilyEventBus eventBus;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public record PollVoteDto(UUID memberId, String memberName, String color, int optionIndex) {}

    public record PollResponse(UUID id, String question, List<String> options, List<PollVoteDto> votes, Instant createdAt) {}

    public record CreatePollRequest(@NotBlank String question, @NotNull List<String> options) {}

    public record CastVoteRequest(@NotNull UUID memberId, int optionIndex) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<PollResponse>>> active(@AuthenticationPrincipal Family family) {
        List<PollResponse> polls = pollRepository.findByFamilyAndClosedAtIsNullOrderByCreatedAtDesc(family)
                .stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(new ApiResponse<>(polls, ""));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<PollResponse>> create(
            @Valid @RequestBody CreatePollRequest request,
            @AuthenticationPrincipal Family family
    ) {
        List<String> cleanOptions = request.options().stream()
                .map(s -> s == null ? "" : s.trim())
                .filter(s -> !s.isEmpty())
                .toList();
        if (cleanOptions.size() < 2 || cleanOptions.size() > 6) {
            throw new BadRequestException("A poll needs between 2 and 6 options.");
        }
        FamilyPoll poll = new FamilyPoll();
        poll.setFamily(family);
        poll.setQuestion(request.question().trim());
        poll.setOptionsJson(objectMapper.writeValueAsString(cleanOptions));
        poll.setCreatedAt(Instant.now(clock));
        FamilyPoll saved = pollRepository.save(poll);
        eventBus.publish(family.getId(), "alerts");
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(toDto(saved), "Poll created"));
    }

    @PostMapping("/{id}/vote")
    @Transactional
    public ResponseEntity<ApiResponse<PollResponse>> vote(
            @PathVariable UUID id,
            @Valid @RequestBody CastVoteRequest request,
            @AuthenticationPrincipal Family family
    ) {
        FamilyPoll poll = pollRepository.findByIdAndFamily(id, family)
                .filter(p -> p.getClosedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Poll", id));
        List<String> options = parseOptions(poll.getOptionsJson());
        if (request.optionIndex() < 0 || request.optionIndex() >= options.size()) {
            throw new BadRequestException("Invalid poll option.");
        }
        FamilyMember member = memberRepository.findById(request.memberId())
                .filter(m -> m.getFamily().getId().equals(family.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.memberId()));

        FamilyPollVote vote = voteRepository.findByPollAndMember(poll, member)
                .orElseGet(FamilyPollVote::new);
        vote.setPoll(poll);
        vote.setMember(member);
        vote.setOptionIndex(request.optionIndex());
        vote.setVotedAt(Instant.now(clock));
        voteRepository.save(vote);
        eventBus.publish(family.getId(), "alerts");
        return ResponseEntity.ok(new ApiResponse<>(toDto(poll), "Vote recorded"));
    }

    @PostMapping("/{id}/close")
    @Transactional
    public ResponseEntity<Void> close(@PathVariable UUID id, @AuthenticationPrincipal Family family) {
        FamilyPoll poll = pollRepository.findByIdAndFamily(id, family)
                .orElseThrow(() -> new ResourceNotFoundException("Poll", id));
        if (poll.getClosedAt() == null) {
            poll.setClosedAt(Instant.now(clock));
            pollRepository.save(poll);
            eventBus.publish(family.getId(), "alerts");
        }
        return ResponseEntity.noContent().build();
    }

    private PollResponse toDto(FamilyPoll poll) {
        List<String> options = parseOptions(poll.getOptionsJson());
        List<PollVoteDto> votes = voteRepository.findByPoll(poll).stream()
                .map(v -> new PollVoteDto(
                        v.getMember().getId(),
                        v.getMember().getName(),
                        v.getMember().getColor().toValue(),
                        v.getOptionIndex()
                ))
                .toList();
        return new PollResponse(poll.getId(), poll.getQuestion(), options, votes, poll.getCreatedAt());
    }

    private List<String> parseOptions(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }
}
