package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalTime;
import java.util.UUID;

/**
 * How a family sells play time: the price, and the limits a parent may switch on for
 * kids (parents are never limited). No row means the defaults below.
 */
@Entity
@Table(name = "game_settings")
@Getter
@Setter
public class GameSettings {
    @Id
    @Column(name = "family_id")
    private UUID familyId;

    private boolean enabled = true;
    private int pointsPerBlock = 1;
    /** 1 point per 2 minutes by default (user, 2026-11-29). */
    private int blockMinutes = 2;
    private boolean allowedHoursEnabled;
    private LocalTime allowedFrom;
    private LocalTime allowedUntil;
    private boolean dailyCapEnabled;
    private Integer dailyCapMinutes;
    private boolean choresFirst;
    private boolean pinToStart;
    /** The most points a kid may spend on one session (parents are not limited). */
    private int maxPointsPerSession = 15;
    /** Whether a player may add time when a game's time runs out (user, 2026-12-14). */
    private boolean addTimeEnabled = true;
}
