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

/** A status tile a home-lab script pushed through the extension API, shown until it expires. */
@Entity
@Table(name = "ext_widget")
@Getter
@Setter
public class ExtWidget {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(nullable = false, length = 40)
    private String source;

    @Column(name = "widget_key", nullable = false, length = 40)
    private String widgetKey;

    @Column(nullable = false, length = 40)
    private String title;

    @Column(nullable = false, length = 60)
    private String value;

    @Column(length = 120)
    private String detail;

    @Column(nullable = false, length = 20)
    private String icon;

    @Column(nullable = false, length = 10)
    private String tone;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Whether the wall shows it before a parent has chosen; false for tiles a parent picks (smart plugs). */
    @Column(name = "default_visible", nullable = false)
    private boolean defaultVisible = true;
}
