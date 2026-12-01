package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * A code from the authenticator app being added, proving it has the new secret.
 *
 * @param code the 6 digits the app shows now
 */
public record AuthenticatorConfirmRequest(
        @NotBlank(message = "Enter the 6-digit code from the app")
        String code
) {
}
