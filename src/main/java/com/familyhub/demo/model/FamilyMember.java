package com.familyhub.demo.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
public class FamilyMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotNull
    @ManyToOne
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @NotBlank
    @Column(nullable = false)
    private String name;

    /** A named colour or a custom #rrggbb; stored as the enum did, see {@code FamilyColorConverter}. */
    @Convert(converter = FamilyColorConverter.class)
    @NotNull
    @Column(nullable = false)
    private FamilyColor color;

    /** None, {@code builtin:<key>}, an https link or a picture data URL; see {@code MemberAvatars}. */
    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    /** The look a screen switches to when this member is tapped; null for the screen's own. See {@code MemberThemes}. */
    @Column(name = "theme", length = 100)
    private String theme;

    /** Their look after sunset, in the same forms as {@code theme}; null keeps the day look on. */
    @Column(name = "night_theme", length = 100)
    private String nightTheme;

    /** A hat worn over their picture (see MemberHats); null for none. */
    @Column(name = "hat", length = 20)
    private String hat;

    /** Where the member is listed in their family, from 0; new members go last. */
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Email
    private String email;

    /** Whether this member receives alert emails via the family SMTP inbox. */
    @Column(name = "email_alerts_enabled", nullable = false)
    private boolean emailAlertsEnabled = false;

    /** Whether this member receives outbound Web Push alerts on subscribed devices. */
    @Column(name = "push_alerts_enabled", nullable = false)
    private boolean pushAlertsEnabled = true;

    /** Optional personal ntfy topic URL (https://ntfy.sh/<topic>) for phone push via ntfy app. */
    @Column(name = "ntfy_topic_url", length = 512)
    private String ntfyTopicUrl;

    /** Whether this member receives push alerts via ntfy. */
    @Column(name = "ntfy_alerts_enabled", nullable = false)
    private boolean ntfyAlertsEnabled = false;

    @Column(name = "birth_month")
    private Integer birthMonth;

    @Column(name = "birth_day")
    private Integer birthDay;

    @Column(name = "birth_year")
    private Integer birthYear;

    /** Parents approve chores; existing members are parents until a parent says otherwise. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MemberRole role = MemberRole.PARENT;

    /** BCrypt hash of a parent's own PIN; never leaves the server or goes into a backup. */
    @Column(name = "pin_hash", length = 100)
    private String pinHash;

    @Column(name = "pin_failed_attempts", nullable = false)
    private int pinFailedAttempts;

    @Column(name = "pin_locked_until")
    private Instant pinLockedUntil;

    /**
     * A parent's authenticator-app secret, base32, encrypted with the token encryption
     * key. Like the PIN it never leaves the server or goes into a backup. Null when the
     * parent uses only their PIN.
     */
    @Column(name = "totp_secret", length = 255)
    private String totpSecret;

    /** A new app being added, encrypted the same way; it takes over once a code from it is typed. */
    @Column(name = "totp_pending_secret", length = 255)
    private String totpPendingSecret;

    /** The 30-second step of the last app code used, so a code works only once. */
    @Column(name = "totp_last_step")
    private Long totpLastStep;

    /** True for a parent who can unlock with an authenticator-app code as well as their PIN. */
    public boolean hasAuthenticator() {
        return totpSecret != null;
    }

    /** Turns the app off and forgets any app being added. */
    public void clearAuthenticator() {
        totpSecret = null;
        totpPendingSecret = null;
        totpLastStep = null;
    }

    /** True for a parent who has set a PIN. */
    public boolean hasPin() {
        return pinHash != null;
    }

    /** The birthday as one value, or null when none is set. */
    public com.familyhub.demo.dto.MemberBirthday getBirthday() {
        if (birthMonth == null || birthDay == null) {
            return null;
        }
        return new com.familyhub.demo.dto.MemberBirthday(birthMonth, birthDay, birthYear);
    }

    /** Sets or clears (null) the birthday; callers validate first. */
    public void setBirthday(com.familyhub.demo.dto.MemberBirthday birthday) {
        this.birthMonth = birthday == null ? null : birthday.month();
        this.birthDay = birthday == null ? null : birthday.day();
        this.birthYear = birthday == null ? null : birthday.year();
    }
}
