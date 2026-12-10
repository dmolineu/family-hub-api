package com.familyhub.demo.model;

import com.familyhub.demo.dto.MemberBirthday;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A relative or friend with no profile, kept for their birthday: shown with the members'
 * birthdays on the screensaver, the home card and the calendar.
 */
@Entity
@Table(name = "birthday_contact")
@Getter
@Setter
public class BirthdayContact {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "birth_month", nullable = false)
    private Integer birthMonth;

    @Column(name = "birth_day", nullable = false)
    private Integer birthDay;

    /** Null when the year is not known or kept private. */
    @Column(name = "birth_year")
    private Integer birthYear;

    /** None, a built-in picture key, an https link or a small picture (see MemberAvatars). */
    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The birthday as one value. */
    public MemberBirthday getBirthday() {
        return new MemberBirthday(birthMonth, birthDay, birthYear);
    }

    /** Sets the birthday; callers validate it first. */
    public void setBirthday(MemberBirthday birthday) {
        this.birthMonth = birthday.month();
        this.birthDay = birthday.day();
        this.birthYear = birthday.year();
    }
}
