package com.familyhub.demo.dto;

import com.familyhub.demo.model.BirthdayContact;

import java.util.UUID;

/** A birthday contact as the app shows it. */
public record BirthdayContactResponse(UUID id, String name, MemberBirthday birthday, String avatarUrl) {

    /** Maps a stored contact. */
    public static BirthdayContactResponse toDto(BirthdayContact contact) {
        return new BirthdayContactResponse(
                contact.getId(), contact.getName(), contact.getBirthday(), contact.getAvatarUrl());
    }
}
