package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A parent's choice to show or hide one Home strip tile. Kept apart from the tile itself,
 * which its script replaces on every push, so the choice outlives the next push.
 */
@Entity
@Table(name = "ext_widget_choice")
@Getter
@Setter
public class ExtWidgetChoice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(nullable = false, length = 40)
    private String source;

    @Column(name = "widget_key", nullable = false, length = 40)
    private String widgetKey;

    @Column(nullable = false)
    private boolean visible;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
