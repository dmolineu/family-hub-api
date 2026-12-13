package com.familyhub.demo.dto;

import com.familyhub.demo.model.FamilyColor;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;

import java.util.UUID;

public record FamilyMemberResponse(
        UUID id,
        String name,
        FamilyColor color,
        String email,
        String avatarUrl,
        MemberBirthday birthday,
        MemberRole role,
        boolean hasPin,
        /** {@code builtin:<id>} or {@code pack:<name>}; null for the screen's own look. */
        String theme,
        /** Their look after sunset, in the same forms; null keeps {@code theme} on at night. */
        String nightTheme,
        /** A hat worn over their picture; null for none. */
        String hat,
        /** True for a parent who can unlock with an authenticator-app code as well as their PIN. */
        boolean hasAuthenticator,
        /** Whether this member receives alert emails via SMTP. */
        boolean emailAlertsEnabled,
        /** Whether this member receives outbound Web Push notifications. */
        boolean pushAlertsEnabled,
        /** Optional personal ntfy topic URL (https://...). */
        String ntfyTopicUrl,
        /** Whether this member receives ntfy push alerts. */
        boolean ntfyAlertsEnabled
) {
    /** The shape before ntfy alerts. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin, String theme,
                                String nightTheme, String hat, boolean hasAuthenticator,
                                boolean emailAlertsEnabled, boolean pushAlertsEnabled) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, theme, nightTheme, hat,
                hasAuthenticator, emailAlertsEnabled, pushAlertsEnabled, null, false);
    }

    /** The shape before per-member alert channel toggles. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin, String theme,
                                String nightTheme, String hat, boolean hasAuthenticator) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, theme, nightTheme, hat,
                hasAuthenticator, false, true, null, false);
    }
    /** The shape before authenticator apps. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin, String theme,
                                String nightTheme, String hat) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, theme, nightTheme, hat, false);
    }

    /** The shape before hats. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin, String theme,
                                String nightTheme) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, theme, nightTheme, null);
    }

    /** The shape before members had a night look. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin, String theme) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, theme, null);
    }

    /** The shape before members had their own look. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday, MemberRole role, boolean hasPin) {
        this(id, name, color, email, avatarUrl, birthday, role, hasPin, null);
    }


    /** The shape before roles and PINs existed: a parent without a PIN. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl,
                                MemberBirthday birthday) {
        this(id, name, color, email, avatarUrl, birthday, MemberRole.PARENT, false);
    }

    /** The shape before birthdays existed. */
    public FamilyMemberResponse(UUID id, String name, FamilyColor color, String email, String avatarUrl) {
        this(id, name, color, email, avatarUrl, null);
    }

    public static FamilyMemberResponse toDto(FamilyMember familyMember) {
        return new FamilyMemberResponse(
                familyMember.getId(),
                familyMember.getName(),
                familyMember.getColor(),
                familyMember.getEmail(),
                familyMember.getAvatarUrl(),
                familyMember.getBirthday(),
                familyMember.getRole(),
                familyMember.hasPin(),
                familyMember.getTheme(),
                familyMember.getNightTheme(),
                familyMember.getHat(),
                familyMember.hasAuthenticator(),
                familyMember.isEmailAlertsEnabled(),
                familyMember.isPushAlertsEnabled(),
                familyMember.getNtfyTopicUrl(),
                familyMember.isNtfyAlertsEnabled()
        );
    }
}
