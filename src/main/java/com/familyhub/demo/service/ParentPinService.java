package com.familyhub.demo.service;

import com.familyhub.demo.dto.FamilyMemberResponse;
import com.familyhub.demo.dto.MemberPinRequest;
import com.familyhub.demo.dto.MemberRoleRequest;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.PinRequiredException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.TrustedPhoneRepository;
import com.familyhub.demo.security.Totp;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Parents and kids, and each parent's own PIN.
 *
 * <p>Entering a PIN always starts by naming the parent, so five wrong tries lock only
 * that parent's PIN, for 15 minutes. Roles and PINs change only with the family
 * password, because the family shares one login and anyone at the wall could otherwise
 * set a PIN or make themselves a parent.
 *
 * <p>Wherever a PIN is asked for, three things are accepted (user, 2026-11-30):
 * <ul>
 *   <li>the parent's 4-digit PIN;</li>
 *   <li>a 6-digit code from their authenticator app, if they added one. Either one
 *       unlocks: the app is a convenience, not a second factor, which the user accepted
 *       because FamilyHub is not reachable from outside the house;</li>
 *   <li>a pass from {@link #unlock}, good for five minutes, so the steps after an
 *       unlock need not ask again.</li>
 * </ul>
 * A parent's own phone can be trusted after one PIN ({@link TrustedPhoneService}); its passes
 * do all a PIN does except the steps guarded by {@link #requireTypedPin}.
 *
 * <p>PINs and codes share the five tries. The app's pad checks for a PIN at the 4th digit,
 * so a parent typing a code uses one try on the way, which the right code then clears.
 * A pass that has ended is not a guess (it cannot be guessed) and is not counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ParentPinService {
    /** HTTP header carrying a 5-minute parent pass issued by {@link #unlock}. */
    public static final String PARENT_PASS_HEADER = "X-Parent-Pass";
    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final FamilyMemberRepository familyMemberRepository;
    private final PinAttemptRecorder pinAttemptRecorder;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final ParentPassStore parentPassStore;
    private final TokenEncryptionService tokenEncryptionService;
    private final TrustedPhoneRepository trustedPhoneRepository;

    /**
     * Checks a parent's PIN, app code or pass, as {@link #verify} does, and returns a
     * pass for the steps that follow. A pass given in returns that same pass, so using
     * it never makes it last longer than five minutes from the unlock.
     *
     * @throws AccessDeniedException for a kid, a wrong or locked PIN or code, or an ended pass (403)
     * @throws BadRequestException   when the parent has not set a PIN yet (400)
     */
    public ParentPassStore.Pass unlock(Family family, UUID parentMemberId, String proof) {
        FamilyMember parent = verify(family, parentMemberId, proof);
        return parentPassStore.find(family.getId(), proof)
                .orElseGet(() -> parentPassStore.issue(family.getId(), parent.getId()));
    }

    /**
     * Makes a member a parent or a kid. A kid's PIN is removed, and the last parent
     * cannot become a kid.
     *
     * @throws AccessDeniedException when the family password is wrong (403)
     * @throws BadRequestException   when the change would leave no parent (400)
     */
    @Transactional
    public FamilyMemberResponse setRole(Family family, UUID memberId, MemberRoleRequest request) {
        requireFamilyPassword(family, request.password());
        FamilyMember member = requireMember(family, memberId);
        if (member.getRole() == request.role()) {
            return FamilyMemberResponse.toDto(member);
        }
        if (request.role() == MemberRole.KID
                && familyMemberRepository.countByFamilyAndRole(family, MemberRole.PARENT) <= 1) {
            throw new BadRequestException("A family needs at least one parent to approve chores.");
        }
        member.setRole(request.role());
        if (request.role() == MemberRole.KID) {
            member.setPinHash(null);
            member.setPinFailedAttempts(0);
            member.setPinLockedUntil(null);
            member.clearAuthenticator();
            parentPassStore.revoke(member.getId());
            forgetPhones(member);
        }
        log.info("Member role changed, memberId={}, familyId={}, role={}", memberId, family.getId(), request.role());
        return FamilyMemberResponse.toDto(familyMemberRepository.save(member));
    }

    /**
     * Sets or replaces a parent's PIN and clears any lock on it. Their trusted phones must
     * type the new PIN once, so changing it also cuts off a lost phone. Needs the family
     * password, or, for a parent with an authenticator app, a code from their own app
     * (a forgotten PIN). The code counts against the parent's tries like any other.
     *
     * @throws AccessDeniedException when the family password or code is wrong (403)
     * @throws BadRequestException   when the member is a kid, or a code is given for a
     *                               parent without an app or is not 6 digits (400)
     */
    @Transactional
    public void setPin(Family family, UUID memberId, MemberPinRequest request) {
        if (request.code() != null && !request.code().isBlank()) {
            FamilyMember member = requireMember(family, memberId);
            if (!member.hasAuthenticator()) {
                throw new BadRequestException(member.getName()
                        + " hasn't set up an authenticator app. Use the family password.");
            }
            if (!request.code().matches("\\d{" + Totp.DIGITS + "}")) {
                throw new BadRequestException("Enter the 6-digit code from your authenticator app.");
            }
            verify(family, memberId, request.code());
        } else {
            requireFamilyPassword(family, request.password());
        }
        FamilyMember member = requireMember(family, memberId);
        if (member.getRole() != MemberRole.PARENT) {
            throw new BadRequestException("Only parents have a PIN. Make " + member.getName() + " a parent first.");
        }
        member.setPinHash(passwordEncoder.encode(request.pin()));
        member.setPinFailedAttempts(0);
        member.setPinLockedUntil(null);
        familyMemberRepository.save(member);
        forgetPhones(member);
        log.info("Parent PIN set, memberId={}, familyId={}", memberId, family.getId());
    }

    /**
     * Checks a parent's PIN, app code or pass and returns that parent. Wrong PINs and
     * codes are counted even though the request fails; the fifth locks this parent for
     * 15 minutes, PIN and app alike.
     *
     * @param proof the 4-digit PIN, a 6-digit app code, or a pass from {@link #unlock}
     * @throws AccessDeniedException for a kid, a wrong or locked PIN or code, or an ended pass (403)
     * @throws BadRequestException   when the parent has not set a PIN yet (400)
     */
    public FamilyMember verify(Family family, UUID parentMemberId, String proof) {
        FamilyMember parent = requireMember(family, parentMemberId);
        if (parent.getRole() != MemberRole.PARENT) {
            throw new AccessDeniedException("Only a parent can do this.");
        }
        if (!parent.hasPin()) {
            throw new BadRequestException(parent.getName() + " hasn't set a PIN yet. Set one on their profile.");
        }
        if (proof != null && proof.startsWith(ParentPassStore.PREFIX)) {
            return verifyPass(family, parent, proof);
        }
        Instant now = Instant.now(clock);
        if (parent.getPinLockedUntil() != null && parent.getPinLockedUntil().isAfter(now)) {
            long minutes = Math.max(1, (Duration.between(now, parent.getPinLockedUntil()).toSeconds() + 59) / 60);
            throw new AccessDeniedException(parent.getName() + "'s PIN is locked after too many wrong tries. Try again in "
                    + minutes + (minutes == 1 ? " minute." : " minutes."));
        }
        boolean isAppCode = parent.hasAuthenticator() && proof != null && proof.length() == Totp.DIGITS;
        boolean right = isAppCode
                ? checkAppCode(parent, proof, now)
                : proof != null && passwordEncoder.matches(proof, parent.getPinHash());
        if (!right) {
            String wrong = isAppCode ? "Wrong code" : "Wrong PIN";
            int attempts = parent.getPinFailedAttempts() + 1;
            if (attempts >= MAX_ATTEMPTS) {
                pinAttemptRecorder.record(parent.getId(), 0, now.plus(LOCK_DURATION));
                log.warn("Parent PIN locked, memberId={}, familyId={}", parent.getId(), family.getId());
                throw new AccessDeniedException(wrong + ". " + parent.getName()
                        + "'s PIN is now locked for 15 minutes.");
            }
            pinAttemptRecorder.record(parent.getId(), attempts, null);
            int left = MAX_ATTEMPTS - attempts;
            throw new AccessDeniedException(wrong + " for " + parent.getName() + ". " + left
                    + (left == 1 ? " try left." : " tries left."));
        }
        if (parent.getPinFailedAttempts() > 0 || parent.getPinLockedUntil() != null) {
            pinAttemptRecorder.record(parent.getId(), 0, null);
        }
        return parent;
    }

    /** A pass stands in only for the parent it was issued to, and only while it lasts. */
    private FamilyMember verifyPass(Family family, FamilyMember parent, String token) {
        Optional<ParentPassStore.Pass> pass = parentPassStore.find(family.getId(), token);
        if (pass.isEmpty() || !pass.get().memberId().equals(parent.getId())) {
            throw new AccessDeniedException(parent.getName() + "'s unlock has ended. Enter a PIN again.");
        }
        return parent;
    }

    /**
     * Requires a valid 5-minute parent pass ({@value #PARENT_PASS_HEADER}) whenever this
     * family has at least one parent with a PIN set. Families with no parent PIN yet
     * (new families during setup) pass through, matching the UI's {@code ParentLock} rule.
     */
    public void requireParentPassIfConfigured(Family family, String passToken) {
        if (!hasAnyParentPin(family)) {
            return;
        }
        if (passToken == null || parentPassStore.find(family.getId(), passToken).isEmpty()) {
            throw new AccessDeniedException("A parent's PIN is required for this.");
        }
    }

    /**
     * Like {@link #requireParentPassIfConfigured}, but a pass a trusted phone got without a
     * PIN will not do. For the steps the user kept behind the PIN on their own phone
     * (2026-12-14): restoring a backup, deleting the family, adding or removing people and
     * devices, authenticator apps, and deleting photos.
     *
     * @throws PinRequiredException when a PIN must be typed first (403)
     */
    public void requireTypedPin(Family family, String passToken) {
        if (hasAnyParentPin(family) && !isTyped(family, passToken)) {
            throw new PinRequiredException();
        }
    }

    /**
     * {@link #verify}, refusing a pass a trusted phone got without a PIN.
     *
     * @throws PinRequiredException for such a pass (403)
     */
    public FamilyMember verifyTypedPin(Family family, UUID parentMemberId, String proof) {
        FamilyMember parent = verify(family, parentMemberId, proof);
        if (proof.startsWith(ParentPassStore.PREFIX) && !isTyped(family, proof)) {
            throw new PinRequiredException();
        }
        return parent;
    }

    private boolean isTyped(Family family, String passToken) {
        return parentPassStore.find(family.getId(), passToken).filter(pass -> !pass.fromPhone()).isPresent();
    }

    private void forgetPhones(FamilyMember member) {
        trustedPhoneRepository.deleteByMemberId(member.getId());
        parentPassStore.revokeFromPhones(member.getId());
    }

    /**
     * Kids may update their own picture or colour without a PIN, while editing any parent's
     * profile or changing any member's email (which authorises Family Inbox senders) requires
     * a parent pass whenever parent PINs are configured.
     */
    public void requireParentPassForMemberUpdateIfConfigured(Family family, UUID targetMemberId,
                                                             String newEmail, String passToken) {
        if (!hasAnyParentPin(family)) {
            return;
        }
        FamilyMember target = requireMember(family, targetMemberId);
        String currentEmail = target.getEmail() == null ? "" : target.getEmail().trim();
        String incomingEmail = newEmail == null ? "" : newEmail.trim();
        boolean emailChanged = !currentEmail.equalsIgnoreCase(incomingEmail);
        if (target.getRole() == MemberRole.PARENT || emailChanged) {
            requireParentPassIfConfigured(family, passToken);
        }
    }

    /**
     * True when the request acts as a parent: it carries a live parent pass, or the family
     * has no parent PIN yet (so, as in {@link #requireParentPassIfConfigured}, nobody is
     * held back). For steps that are allowed either way but differ for parents, such as a
     * Movie Night ask that goes to Seerr at once instead of waiting.
     */
    public boolean actsAsParent(Family family, String passToken) {
        if (!hasAnyParentPin(family)) {
            return true;
        }
        return passToken != null && parentPassStore.find(family.getId(), passToken).isPresent();
    }

    /** True when at least one parent in the family has configured a PIN. */
    public boolean hasAnyParentPin(Family family) {
        return familyMemberRepository.findByFamily(family).stream()
                .anyMatch(m -> m.getRole() == MemberRole.PARENT && m.hasPin());
    }

    /**
     * True for a code from this parent's app that has not been used yet. The used step
     * is saved at once (its own transaction), so the same code cannot be replayed.
     */
    private boolean checkAppCode(FamilyMember parent, String code, Instant now) {
        byte[] secret = Totp.base32Decode(tokenEncryptionService.decrypt(parent.getTotpSecret()));
        OptionalLong step = Totp.matchingStep(secret, code, now);
        if (step.isEmpty() || (parent.getTotpLastStep() != null && step.getAsLong() <= parent.getTotpLastStep())) {
            return false;
        }
        pinAttemptRecorder.recordTotpStep(parent.getId(), step.getAsLong());
        parent.setTotpLastStep(step.getAsLong());
        return true;
    }

    private void requireFamilyPassword(Family family, String password) {
        if (password == null || !passwordEncoder.matches(password, family.getPasswordHash())) {
            throw new AccessDeniedException("That isn't the password this family signs in with.");
        }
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
