package com.familyhub.demo.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Authenticator-app codes, checked against the RFC 6238 test vectors (SHA-1, 8 digits there, 6 here). */
class TotpTest {
    /** The RFC 6238 SHA-1 test secret, "12345678901234567890" in ASCII. */
    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void codesMatchTheRfcVectorsCutToSixDigits() {
        // RFC 6238 Appendix B gives 8-digit codes; a 6-digit code is the last 6 of them.
        assertThat(Totp.code(RFC_SECRET, 59L / 30)).isEqualTo("287082");
        assertThat(Totp.code(RFC_SECRET, 1111111109L / 30)).isEqualTo("081804");
        assertThat(Totp.code(RFC_SECRET, 1234567890L / 30)).isEqualTo("005924");
        assertThat(Totp.code(RFC_SECRET, 2000000000L / 30)).isEqualTo("279037");
    }

    @Test
    void theCurrentCodeMatchesAndGivesItsStep() {
        Instant now = Instant.ofEpochSecond(1111111109L);

        assertThat(Totp.matchingStep(RFC_SECRET, "081804", now)).hasValue(1111111109L / 30);
    }

    @Test
    void oneStepOfClockDriftEitherWayIsAccepted() {
        long step = 1111111109L / 30;
        Instant now = Instant.ofEpochSecond(step * 30 + 5);

        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now)).hasValue(step - 1);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now)).hasValue(step + 1);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step - 2), now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now)).isEmpty();
    }

    @Test
    void aWrongOrMalformedCodeMatchesNothing() {
        Instant now = Instant.ofEpochSecond(1111111109L);

        assertThat(Totp.matchingStep(RFC_SECRET, "081805", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, "81804", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, "abcdef", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, null, now)).isEmpty();
    }

    @Test
    void base32RoundTripsAndMatchesTheRfc4648Vector() {
        assertThat(Totp.base32Encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(Totp.base32Decode("MZXW6YTBOI")).isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
        assertThat(Totp.base32Decode("mzxw 6ytb oi")).isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void base32RejectsLettersOutsideItsAlphabet() {
        assertThatThrownBy(() -> Totp.base32Decode("MZXW1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNewSecretIsTwentyRandomBytes() {
        byte[] first = Totp.newSecret();
        byte[] second = Totp.newSecret();

        assertThat(first).hasSize(20);
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void theSetupLinkNamesFamilyHubAndThePerson() {
        String uri = Totp.otpauthUri("MZXW6YTBOI", "Mom & Dad's");

        assertThat(uri).isEqualTo("otpauth://totp/FamilyHub:Mom%20%26%20Dad%27s"
                + "?secret=MZXW6YTBOI&issuer=FamilyHub&algorithm=SHA1&digits=6&period=30");
    }
}
