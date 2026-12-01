package com.familyhub.demo.dto;

/**
 * What a parent's authenticator app needs to start giving codes. Shown once, while the
 * parent adds the app; the server keeps the secret encrypted and never sends it again.
 *
 * @param secret     the secret in base32, for typing in by hand
 * @param otpauthUri the same secret as the link a QR code carries
 */
public record AuthenticatorSetupResponse(String secret, String otpauthUri) {
}
