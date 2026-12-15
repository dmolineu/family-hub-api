package com.familyhub.demo.service;

import com.familyhub.demo.dto.TrustedPhoneDtos.TrustedPhoneIssued;
import com.familyhub.demo.dto.TrustedPhoneDtos.TrustedPhoneSummary;
import com.familyhub.demo.exception.PinRequiredException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.TrustedPhone;
import com.familyhub.demo.repository.TrustedPhoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Parents' own phones, which are not asked for a PIN (user, 2026-12-14).
 *
 * <p>"Who uses this device?" is only a note in the browser, so it cannot stand in for a PIN.
 * Instead one typed PIN gives the phone a secret, and the phone swaps the secret for the
 * same five-minute pass a PIN gives, marked as coming from a phone. Steps that still want a
 * typed PIN refuse that kind ({@link ParentPinService#requireTypedPin}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrustedPhoneService {
    private static final String PREFIX = "tp_";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TrustedPhoneRepository trustedPhoneRepository;
    private final ParentPassStore parentPassStore;
    private final Clock clock;

    /**
     * Trusts a phone for the parent whose PIN was just typed on it.
     *
     * @param passToken that parent's pass; one from a trusted phone will not do, so a phone
     *                  cannot pass its trust on
     * @throws PinRequiredException without such a pass (403)
     */
    @Transactional
    public TrustedPhoneIssued trust(Family family, String label, String passToken) {
        ParentPassStore.Pass pass = parentPassStore.find(family.getId(), passToken)
                .filter(found -> !found.fromPhone())
                .orElseThrow(PinRequiredException::new);
        byte[] random = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(random);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        TrustedPhone phone = new TrustedPhone();
        phone.setFamilyId(family.getId());
        phone.setMemberId(pass.memberId());
        phone.setLabel(label.trim());
        phone.setTokenHash(DeviceTokenService.sha256Hex(token));
        phone.setCreatedAt(Instant.now(clock));
        TrustedPhone saved = trustedPhoneRepository.save(phone);
        log.info("Phone trusted, phoneId={}, memberId={}, familyId={}", saved.getId(), pass.memberId(), family.getId());
        return new TrustedPhoneIssued(saved.getId(), pass.memberId(), token);
    }

    /**
     * Swaps a phone's secret for a pass.
     *
     * @throws AccessDeniedException when the phone is not trusted (any more) (403)
     */
    @Transactional
    public ParentPassStore.Pass unlock(Family family, String token) {
        TrustedPhone phone = trustedPhoneRepository
                .findByTokenHashAndFamilyId(DeviceTokenService.sha256Hex(token), family.getId())
                .orElseThrow(() -> new AccessDeniedException("This phone isn't trusted any more. Enter a PIN."));
        phone.setLastUsedAt(Instant.now(clock));
        trustedPhoneRepository.save(phone);
        return parentPassStore.issueForPhone(family.getId(), phone.getMemberId());
    }

    /** The family's trusted phones, newest first, without their secrets. */
    @Transactional(readOnly = true)
    public List<TrustedPhoneSummary> list(Family family) {
        return trustedPhoneRepository.findByFamilyIdOrderByCreatedAtDesc(family.getId()).stream()
                .map(TrustedPhoneSummary::of)
                .toList();
    }

    /**
     * Forgets a phone, at once: the passes it may hold end too. That parent's other phones
     * just fetch a new one.
     *
     * @throws ResourceNotFoundException for a phone of another family's (404)
     */
    @Transactional
    public void remove(Family family, UUID id) {
        TrustedPhone phone = trustedPhoneRepository.findByIdAndFamilyId(id, family.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Trusted phone", id));
        trustedPhoneRepository.delete(phone);
        parentPassStore.revokeFromPhones(phone.getMemberId());
        log.info("Phone no longer trusted, phoneId={}, familyId={}", id, family.getId());
    }
}
