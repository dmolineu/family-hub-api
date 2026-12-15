package com.familyhub.demo.service;

import com.familyhub.demo.dto.AuthenticatorSetupResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.security.Totp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Adding and removing a parent's authenticator app (user, 2026-11-30).
 *
 * <p>Adding takes two steps: {@link #start} hands out a new secret for the app to scan,
 * and {@link #confirm} turns it on once a code from it is typed, which proves the app
 * really has it. Until then any app the parent already had keeps working.
 *
 * <p>The parent themself does this with their PIN (or a code or pass), and so can the
 * other parent with theirs: that is how a lost phone is dealt with, so there are no
 * backup codes.
 */
@Slf4j
@Service
public class ParentAuthenticatorService {
    private final FamilyMemberRepository familyMemberRepository;
    private final ParentPinService parentPinService;
    private final ParentPassStore parentPassStore;
    private final TokenEncryptionService tokenEncryptionService;
    private final Clock clock;

    /**
     * @param familyMemberRepository loads and saves the parent
     * @param parentPinService       checks the PIN, code or pass of whoever is making the change
     * @param parentPassStore        ends a parent's passes when their app is removed
     * @param tokenEncryptionService encrypts the secret at rest
     * @param clock                  for checking the confirming code
     */
    public ParentAuthenticatorService(FamilyMemberRepository familyMemberRepository,
                                      ParentPinService parentPinService,
                                      ParentPassStore parentPassStore,
                                      TokenEncryptionService tokenEncryptionService,
                                      Clock clock) {
        this.familyMemberRepository = familyMemberRepository;
        this.parentPinService = parentPinService;
        this.parentPassStore = parentPassStore;
        this.tokenEncryptionService = tokenEncryptionService;
        this.clock = clock;
    }

    /**
     * Makes a new secret for a parent's app and keeps it waiting for a confirming code.
     *
     * @param memberId   the parent getting the app
     * @param approverId who is doing it: that parent or another parent
     * @param proof      the approver's PIN, app code or pass (not a trusted phone's)
     * @return the secret and the link for a QR code
     * @throws AccessDeniedException when the approver's proof is wrong or they are a kid (403)
     * @throws BadRequestException   for a kid, or a parent without a PIN (400)
     */
    @Transactional
    public AuthenticatorSetupResponse start(Family family, UUID memberId, UUID approverId, String proof) {
        FamilyMember member = requireMember(family, memberId);
        if (member.getRole() != MemberRole.PARENT) {
            throw new BadRequestException("Only parents can use an authenticator app.");
        }
        if (!member.hasPin()) {
            throw new BadRequestException(member.getName() + " needs a PIN before adding an authenticator app.");
        }
        parentPinService.verifyTypedPin(family, approverId, proof);
        String secret = Totp.base32Encode(Totp.newSecret());
        member.setTotpPendingSecret(tokenEncryptionService.encrypt(secret));
        familyMemberRepository.save(member);
        log.info("Authenticator app being added, memberId={}, approverId={}, familyId={}",
                memberId, approverId, family.getId());
        return new AuthenticatorSetupResponse(secret, Totp.otpauthUri(secret, member.getName()));
    }

    /**
     * Turns the waiting app on once a code from it matches. That code is then used up.
     *
     * @throws BadRequestException when nothing is waiting or the code does not match (400)
     */
    @Transactional
    public FamilyMember confirm(Family family, UUID memberId, String code) {
        FamilyMember member = requireMember(family, memberId);
        if (member.getTotpPendingSecret() == null) {
            throw new BadRequestException("Start adding the authenticator app again.");
        }
        byte[] secret = Totp.base32Decode(tokenEncryptionService.decrypt(member.getTotpPendingSecret()));
        OptionalLong step = Totp.matchingStep(secret, code, Instant.now(clock));
        if (step.isEmpty()) {
            throw new BadRequestException(
                    "That code doesn't match. Check the phone's clock is right and try the newest code.");
        }
        member.setTotpSecret(member.getTotpPendingSecret());
        member.setTotpPendingSecret(null);
        member.setTotpLastStep(step.getAsLong());
        log.info("Authenticator app added, memberId={}, familyId={}", memberId, family.getId());
        return familyMemberRepository.save(member);
    }

    /**
     * Removes a parent's app (and any app being added), and ends their passes, so a
     * lost phone stops working at once.
     *
     * @param approverId that parent or another parent
     * @param proof      the approver's PIN, app code or pass (not a trusted phone's)
     * @throws AccessDeniedException when the approver's proof is wrong or they are a kid (403)
     */
    @Transactional
    public void remove(Family family, UUID memberId, UUID approverId, String proof) {
        FamilyMember member = requireMember(family, memberId);
        parentPinService.verifyTypedPin(family, approverId, proof);
        member.clearAuthenticator();
        familyMemberRepository.save(member);
        parentPassStore.revoke(memberId);
        log.info("Authenticator app removed, memberId={}, approverId={}, familyId={}",
                memberId, approverId, family.getId());
    }

    private FamilyMember requireMember(Family family, UUID memberId) {
        FamilyMember member = familyMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", memberId));
        if (!member.getFamily().getId().equals(family.getId())) {
            throw new AccessDeniedException("Unauthorized");
        }
        return member;
    }
}
