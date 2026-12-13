package com.familyhub.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/** A kid's own daily Learn limit, in place of the family's. */
@Entity
@Table(name = "learn_member_limit")
@Getter
@Setter
public class LearnMemberLimit {

    @Id
    @Column(name = "member_id")
    private UUID memberId;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "daily_minutes", nullable = false)
    private int dailyMinutes;
}
