package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Something in the family's rewards shop, priced in chore points. */
@Entity
@Table(name = "reward")
@Getter
@Setter
public class Reward {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @Column(nullable = false, length = 60)
    private String title;

    @Column(length = 200)
    private String description;

    @Column(nullable = false)
    private int points;

    /** One emoji shown beside the title; null for none. */
    @Column(length = 16)
    private String icon;

    /** The members it is offered to; empty means everyone. */
    @ManyToMany
    @JoinTable(name = "reward_member",
            joinColumns = @JoinColumn(name = "reward_id"),
            inverseJoinColumns = @JoinColumn(name = "member_id"))
    private Set<FamilyMember> members = new HashSet<>();

    /** True when the member may ask for it: it is for everyone, or for them. */
    public boolean isOfferedTo(FamilyMember member) {
        return members.isEmpty() || members.stream().anyMatch(m -> m.getId().equals(member.getId()));
    }

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Set when a parent removes it from the shop; null while it is on offer. */
    @Column(name = "archived_at")
    private Instant archivedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
