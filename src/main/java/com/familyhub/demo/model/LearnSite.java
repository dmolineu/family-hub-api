package com.familyhub.demo.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** One site on the family's Learn list, chosen by a parent. */
@Entity
@Table(name = "learn_site")
@Getter
@Setter
public class LearnSite {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @Column(nullable = false, length = 60)
    private String title;

    /** An http or https address (checked when saved). */
    @Column(nullable = false, length = 500)
    private String url;

    @Column(length = 30)
    private String category;

    /** A short emoji shown on the tile. */
    @Column(length = 16)
    private String icon;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LearnSiteKind kind = LearnSiteKind.LINK;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Who sees it; empty means everyone. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "learn_site_member", joinColumns = @JoinColumn(name = "site_id"))
    @Column(name = "member_id")
    private Set<UUID> memberIds = new LinkedHashSet<>();

    /** True when this member may open it. */
    public boolean isFor(UUID memberId) {
        return memberIds.isEmpty() || memberIds.contains(memberId);
    }
}
