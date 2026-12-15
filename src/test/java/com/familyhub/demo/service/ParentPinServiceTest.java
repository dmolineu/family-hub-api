package com.familyhub.demo.service;

import com.familyhub.demo.dto.MemberPinRequest;
import com.familyhub.demo.dto.MemberRoleRequest;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.TrustedPhoneRepository;
import com.familyhub.demo.security.Totp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import static com.familyhub.demo.TestDataFactory.MEMBER_ID;
import static com.familyhub.demo.TestDataFactory.createFamily;
import static com.familyhub.demo.TestDataFactory.createFamilyMember;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The parts of the PIN lockout that need a controllable clock. */
@ExtendWith(MockitoExtension.class)
class ParentPinServiceTest {
    private static final Instant NOW = Instant.parse("2026-10-25T18:00:00Z");

    @Mock
    private FamilyMemberRepository familyMemberRepository;

    @Mock
    private PinAttemptRecorder pinAttemptRecorder;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final TokenEncryptionService encryption =
            new TokenEncryptionService(Base64.getEncoder().encodeToString(new byte[32]));
    private final byte[] secret = Totp.newSecret();
    private final long step = NOW.getEpochSecond() / 30;
    private final TrustedPhoneRepository trustedPhones = mock(TrustedPhoneRepository.class);
    private ParentPassStore passStore;
    private ParentPinService service;
    private Family family;
    private FamilyMember mom;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        passStore = new ParentPassStore(clock);
        service = new ParentPinService(familyMemberRepository, pinAttemptRecorder, passwordEncoder,
                clock, passStore, encryption, trustedPhones);
        family = createFamily();
        mom = createFamilyMember(family);
        mom.setId(MEMBER_ID);
        mom.setName("Mom");
        mom.setRole(MemberRole.PARENT);
        mom.setPinHash(passwordEncoder.encode("2468"));
        // Lenient: a refused family password never gets as far as loading the member.
        lenient().when(familyMemberRepository.findById(MEMBER_ID)).thenReturn(Optional.of(mom));
    }

    @Test
    void aLockSaysHowLongIsLeftAndRefusesEvenTheRightPin() {
        mom.setPinLockedUntil(NOW.plusSeconds(14 * 60 + 1));

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, "2468"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Mom's PIN is locked after too many wrong tries. Try again in 15 minutes.");
        verifyNoInteractions(pinAttemptRecorder);
    }

    @Test
    void anExpiredLockLiftsAndTheRightPinClearsIt() {
        mom.setPinLockedUntil(NOW.minusSeconds(1));

        assertThat(service.verify(family, MEMBER_ID, "2468")).isSameAs(mom);
        verify(pinAttemptRecorder).record(MEMBER_ID, 0, null);
    }

    @Test
    void theFifthWrongTryLocksForFifteenMinutes() {
        mom.setPinFailedAttempts(4);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, "0000"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("locked for 15 minutes");
        verify(pinAttemptRecorder).record(MEMBER_ID, 0, NOW.plusSeconds(15 * 60));
    }

    @Test
    void aParentWithoutAPinIsToldToSetOne() {
        mom.setPinHash(null);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, "2468"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Mom hasn't set a PIN yet. Set one on their profile.");
    }

    @Test
    void aKidCannotApprove() {
        mom.setRole(MemberRole.KID);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, "2468"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Only a parent can do this.");
    }

    private void giveMomAnApp() {
        mom.setTotpSecret(encryption.encrypt(Totp.base32Encode(secret)));
    }

    @Test
    void aRightAppCodeUnlocksAParentWhoHasOneAndIsUsedUp() {
        giveMomAnApp();

        assertThat(service.verify(family, MEMBER_ID, Totp.code(secret, step))).isSameAs(mom);
        verify(pinAttemptRecorder).recordTotpStep(MEMBER_ID, step);
    }

    @Test
    void aCodeFromHalfAMinuteAgoStillWorks() {
        giveMomAnApp();

        assertThat(service.verify(family, MEMBER_ID, Totp.code(secret, step - 1))).isSameAs(mom);
    }

    @Test
    void aCodeAlreadyUsedIsAWrongTry() {
        giveMomAnApp();
        mom.setTotpLastStep(step);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, Totp.code(secret, step)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Wrong code for Mom. 4 tries left.");
        verify(pinAttemptRecorder).record(MEMBER_ID, 1, null);
    }

    @Test
    void aWrongAppCodeCountsLikeAWrongPin() {
        giveMomAnApp();
        mom.setPinFailedAttempts(2);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, "000000"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Wrong code for Mom. 2 tries left.");
        verify(pinAttemptRecorder).record(MEMBER_ID, 3, null);
    }

    @Test
    void aSixDigitCodeFromAParentWithoutAnAppIsAWrongTry() {
        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, Totp.code(secret, step)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Wrong PIN for Mom. 4 tries left.");
        verify(pinAttemptRecorder).record(MEMBER_ID, 1, null);
    }

    @Test
    void theLockAlsoStopsTheRightAppCode() {
        giveMomAnApp();
        mom.setPinLockedUntil(NOW.plusSeconds(60));

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, Totp.code(secret, step)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("locked");
    }

    @Test
    void thePinStillWorksForAParentWithAnApp() {
        giveMomAnApp();

        assertThat(service.verify(family, MEMBER_ID, "2468")).isSameAs(mom);
    }

    @Test
    void unlockingGivesAPassThatStandsInForThePinForFiveMinutes() {
        ParentPassStore.Pass pass = service.unlock(family, MEMBER_ID, "2468");

        assertThat(pass.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(service.verify(family, MEMBER_ID, pass.token())).isSameAs(mom);
    }

    @Test
    void unlockingWithAPassHandsBackThatPassWithoutMoreTime() {
        ParentPassStore.Pass pass = service.unlock(family, MEMBER_ID, "2468");

        assertThat(service.unlock(family, MEMBER_ID, pass.token())).isEqualTo(pass);
    }

    @Test
    void aPassIsNotCountedAsAWrongTryWhenItHasEnded() {
        ParentPassStore.Pass pass = passStore.issue(family.getId(), MEMBER_ID);
        passStore.revoke(MEMBER_ID);

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, pass.token()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Mom's unlock has ended. Enter a PIN again.");
        verify(pinAttemptRecorder, never()).record(any(), anyInt(), any());
    }

    @Test
    void anotherParentsPassDoesNotStandInForMom() {
        ParentPassStore.Pass dads = passStore.issue(family.getId(), java.util.UUID.randomUUID());

        assertThatThrownBy(() -> service.verify(family, MEMBER_ID, dads.token()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Mom's unlock has ended. Enter a PIN again.");
    }

    @Test
    void becomingAKidRemovesTheAppAndEndsTheirPasses() {
        giveMomAnApp();
        mom.setTotpPendingSecret("pending");
        family.setPasswordHash(passwordEncoder.encode("family-pass"));
        ParentPassStore.Pass pass = passStore.issue(family.getId(), MEMBER_ID);
        when(familyMemberRepository.countByFamilyAndRole(family, MemberRole.PARENT)).thenReturn(2L);
        when(familyMemberRepository.save(mom)).thenReturn(mom);

        service.setRole(family, MEMBER_ID, new MemberRoleRequest(MemberRole.KID, "family-pass"));

        assertThat(mom.hasAuthenticator()).isFalse();
        assertThat(mom.getTotpPendingSecret()).isNull();
        assertThat(mom.getTotpLastStep()).isNull();
        assertThat(passStore.find(family.getId(), pass.token())).isEmpty();
    }

    @Test
    void aForgottenPinIsResetWithTheAppCodeInsteadOfTheFamilyPassword() {
        giveMomAnApp();

        service.setPin(family, MEMBER_ID, new MemberPinRequest(null, "1357", Totp.code(secret, step)));

        assertThat(passwordEncoder.matches("1357", mom.getPinHash())).isTrue();
        verify(pinAttemptRecorder).recordTotpStep(MEMBER_ID, step);
    }

    @Test
    void aWrongAppCodeDoesNotResetThePinAndCountsAsAWrongTry() {
        giveMomAnApp();

        assertThatThrownBy(() -> service.setPin(family, MEMBER_ID, new MemberPinRequest(null, "1357", "000000")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Wrong code for Mom. 4 tries left.");
        assertThat(passwordEncoder.matches("2468", mom.getPinHash())).isTrue();
    }

    @Test
    void theOldPinCannotStandInForTheCodeWhenResettingIt() {
        giveMomAnApp();

        assertThatThrownBy(() -> service.setPin(family, MEMBER_ID, new MemberPinRequest(null, "1357", "2468")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Enter the 6-digit code from your authenticator app.");
        verify(pinAttemptRecorder, never()).recordTotpStep(any(), anyLong());
    }

    @Test
    void aCodeCannotResetThePinOfAParentWithoutAnApp() {
        assertThatThrownBy(() -> service.setPin(family, MEMBER_ID, new MemberPinRequest(null, "1357", "123456")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Mom hasn't set up an authenticator app. Use the family password.");
    }

    @Test
    void neitherPasswordNorCodeIsRefused() {
        family.setPasswordHash(passwordEncoder.encode("family-pass"));

        assertThatThrownBy(() -> service.setPin(family, MEMBER_ID, new MemberPinRequest(null, "1357", null)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("That isn't the password this family signs in with.");
    }
}
