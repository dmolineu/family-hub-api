package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * How a family runs Learn: on or off, free or paid at Learn's own rate, and the kids'
 * daily limit (parents are never limited). No row means the defaults below (user,
 * 2026-12-07 and 2026-12-13: free, 30 minutes a day).
 */
@Entity
@Table(name = "learn_settings")
@Getter
@Setter
public class LearnSettings {

    @Id
    @Column(name = "family_id")
    private UUID familyId;

    private boolean enabled = true;

    /** Off: Learn is free. On: kids pay {@code pointsPerBlock} per {@code blockMinutes}. */
    private boolean costsPoints;

    private int pointsPerBlock = 1;

    private int blockMinutes = 5;

    private boolean dailyCapEnabled = true;

    /** The family's limit; a kid's own limit ({@link LearnMemberLimit}) replaces it. */
    private int dailyCapMinutes = 30;
}
