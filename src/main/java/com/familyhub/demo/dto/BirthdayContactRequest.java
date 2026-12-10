package com.familyhub.demo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A relative's or friend's name, birthday and optional photo. */
public record BirthdayContactRequest(
        @NotBlank(message = "Type a name")
        @Size(max = 60, message = "Keep a name to 60 characters")
        String name,

        @NotNull(message = "A birthday is needed")
        @Valid
        MemberBirthday birthday,

        /** Checked by {@code MemberAvatars}: none, a built-in key, an https link or a picture of up to 64 KB. */
        String avatarUrl
) {
}
