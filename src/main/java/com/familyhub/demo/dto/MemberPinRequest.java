package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Sets or changes a parent's own PIN. Confirmed with the family password, or, for a
 * parent who forgot their PIN and has an authenticator app, with a code from that app.
 *
 * @param password the family's sign-in password; may be left out when {@code code} is given
 * @param pin      the new 4-digit PIN
 * @param code     a 6-digit code from this parent's own authenticator app, or null
 */
public record MemberPinRequest(
        String password,

        @NotBlank(message = "Enter a PIN")
        @Pattern(regexp = "\\d{4}", message = "A PIN is 4 digits")
        String pin,

        String code
) {
    /** The shape before app codes: the family password and the new PIN. */
    public MemberPinRequest(String password, String pin) {
        this(password, pin, null);
    }
}
