package com.familyhub.demo.dto;

import com.familyhub.demo.model.TrustedPhone;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/** What the app sends and gets for parents' trusted phones. */
public final class TrustedPhoneDtos {
    private TrustedPhoneDtos() {
    }

    /** Trusts the phone asking; the label helps a parent tell it from others. */
    public record TrustPhoneRequest(@NotBlank @Size(max = 80) String label) {
    }

    /** The phone's secret, sent in place of a PIN. */
    public record PhoneUnlockRequest(@NotBlank @Size(max = 200) String token) {
    }

    /** A newly trusted phone. Its secret is shown this once. */
    public record TrustedPhoneIssued(UUID id, UUID memberId, String token) {
    }

    /** A trusted phone as Settings lists it. */
    public record TrustedPhoneSummary(UUID id, UUID memberId, String label, Instant createdAt, Instant lastUsedAt) {
        /** The phone without its secret's hash. */
        public static TrustedPhoneSummary of(TrustedPhone phone) {
            return new TrustedPhoneSummary(phone.getId(), phone.getMemberId(), phone.getLabel(),
                    phone.getCreatedAt(), phone.getLastUsedAt());
        }
    }
}
