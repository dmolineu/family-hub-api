package com.familyhub.demo.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A calendar event pinned as a countdown chip on the Home dashboard. */
@Entity
@Table(name = "event_countdown", uniqueConstraints = @UniqueConstraint(columnNames = {"family_id", "event_key"}))
@Getter
@Setter
public class EventCountdown {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @NotBlank
    @Column(name = "event_key", nullable = false, length = 255)
    private String eventKey;

    @NotBlank
    @Column(nullable = false, length = 255)
    private String title;

    @NotNull
    @Column(name = "target_date", nullable = false)
    private LocalDate targetDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
