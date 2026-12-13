package com.familyhub.demo.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "family_poll_vote", uniqueConstraints = @UniqueConstraint(columnNames = {"poll_id", "member_id"}))
@Getter
@Setter
public class FamilyPollVote {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "poll_id", nullable = false)
    private FamilyPoll poll;

    @NotNull
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    @Column(name = "option_index", nullable = false)
    private int optionIndex;

    @Column(name = "voted_at", nullable = false)
    private Instant votedAt;
}
