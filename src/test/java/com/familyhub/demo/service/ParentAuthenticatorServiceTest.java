package com.familyhub.demo.service;

import com.familyhub.demo.dto.AuthenticatorSetupResponse;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static com.familyhub.demo.TestDataFactory.createFamily;
import static com.familyhub.demo.TestDataFactory.createFamilyMember;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Turning a parent's authenticator app on and off. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ParentAuthenticatorServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T18:00:00Z");
    private static final long STEP = NOW.getEpochSecond() / 30;

    @Mock
    private FamilyMemberRepository familyMemberRepository;

    @Mock
    private PinAttemptRecorder pinAttemptRecorder;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final TokenEncryptionService encryption =
            new TokenEncryptionService(Base64.getEncoder().encodeToString(new byte[32]));
    private final TrustedPhoneRepository trustedPhones = mock(TrustedPhoneRepository.class);
    private ParentPassStore passStore;
    private ParentAuthenticatorService service;
    private Family family;
    private FamilyMember mom;
    private FamilyMember dad;
    private FamilyMember maya;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        passStore = new ParentPassStore(clock);
        ParentPinService pins = new ParentPinService(familyMemberRepository, pinAttemptRecorder, passwordEncoder,
                clock, passStore, encryption, trustedPhones);
        service = new ParentAuthenticatorService(familyMemberRepository, pins, passStore, encryption, clock);
        family = createFamily();
        mom = member("Mom", MemberRole.PARENT, "2468");
        dad = member("Dad", MemberRole.PARENT, "1357");
        maya = member("Maya", MemberRole.KID, null);
        when(familyMemberRepository.save(any(FamilyMember.class))).thenAnswer(call -> call.getArgument(0));
    }

    private FamilyMember member(String name, MemberRole role, String pin) {
        FamilyMember member = createFamilyMember(family);
        member.setId(UUID.randomUUID());
        member.setName(name);
        member.setRole(role);
        member.setPinHash(pin == null ? null : passwordEncoder.encode(pin));
        when(familyMemberRepository.findById(member.getId())).thenReturn(Optional.of(member));
        return member;
    }

    private byte[] pendingSecret(FamilyMember member) {
        return Totp.base32Decode(encryption.decrypt(member.getTotpPendingSecret()));
    }

    @Test
    void startingGivesASecretAndLinkThatWaitUntilAConfirmingCode() {
        AuthenticatorSetupResponse setup = service.start(family, mom.getId(), mom.getId(), "2468");

        assertThat(setup.secret()).matches("[A-Z2-7]{32}");
        assertThat(setup.otpauthUri()).startsWith("otpauth://totp/FamilyHub:Mom?secret=" + setup.secret());
        assertThat(mom.getTotpPendingSecret()).isNotNull().doesNotContain(setup.secret());
        assertThat(pendingSecret(mom)).isEqualTo(Totp.base32Decode(setup.secret()));
        assertThat(mom.hasAuthenticator()).isFalse();
    }

    @Test
    void theOtherParentCanStartItWithTheirOwnPin() {
        service.start(family, mom.getId(), dad.getId(), "1357");

        assertThat(mom.getTotpPendingSecret()).isNotNull();
    }

    @Test
    void aWrongPinStartsNothing() {
        assertThatThrownBy(() -> service.start(family, mom.getId(), mom.getId(), "0000"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(mom.getTotpPendingSecret()).isNull();
    }

    @Test
    void aKidCannotHaveOne() {
        assertThatThrownBy(() -> service.start(family, maya.getId(), mom.getId(), "2468"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Only parents can use an authenticator app.");
    }

    @Test
    void aParentSetsAPinBeforeAnApp() {
        dad.setPinHash(null);

        assertThatThrownBy(() -> service.start(family, dad.getId(), mom.getId(), "2468"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Dad needs a PIN before adding an authenticator app.");
    }

    @Test
    void theRightCodeTurnsItOnAndUsesUpThatCode() {
        service.start(family, mom.getId(), mom.getId(), "2468");
        byte[] secret = pendingSecret(mom);

        service.confirm(family, mom.getId(), Totp.code(secret, STEP));

        assertThat(mom.hasAuthenticator()).isTrue();
        assertThat(mom.getTotpPendingSecret()).isNull();
        assertThat(mom.getTotpLastStep()).isEqualTo(STEP);
        assertThat(Totp.base32Decode(encryption.decrypt(mom.getTotpSecret()))).isEqualTo(secret);
    }

    @Test
    void aWrongCodeLeavesItOff() {
        service.start(family, mom.getId(), mom.getId(), "2468");

        assertThatThrownBy(() -> service.confirm(family, mom.getId(), "000000"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("That code doesn't match. Check the phone's clock is right and try the newest code.");
        assertThat(mom.hasAuthenticator()).isFalse();
        assertThat(mom.getTotpPendingSecret()).isNotNull();
    }

    @Test
    void confirmingWithNothingStartedIsRefused() {
        assertThatThrownBy(() -> service.confirm(family, mom.getId(), "123456"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Start adding the authenticator app again.");
    }

    @Test
    void startingAgainKeepsTheOldAppWorkingUntilTheNewOneIsConfirmed() {
        service.start(family, mom.getId(), mom.getId(), "2468");
        service.confirm(family, mom.getId(), Totp.code(pendingSecret(mom), STEP));
        String oldSecret = mom.getTotpSecret();

        service.start(family, mom.getId(), mom.getId(), "2468");

        assertThat(mom.getTotpSecret()).isEqualTo(oldSecret);
        assertThat(mom.getTotpPendingSecret()).isNotNull();
    }

    @Test
    void aParentRemovesTheirOwnWithTheirPinAndTheirPassesEnd() {
        mom.setTotpSecret(encryption.encrypt(Totp.base32Encode(Totp.newSecret())));
        mom.setTotpLastStep(STEP);
        ParentPassStore.Pass pass = passStore.issue(family.getId(), mom.getId());

        service.remove(family, mom.getId(), mom.getId(), "2468");

        assertThat(mom.hasAuthenticator()).isFalse();
        assertThat(mom.getTotpLastStep()).isNull();
        assertThat(passStore.find(family.getId(), pass.token())).isEmpty();
    }

    @Test
    void theOtherParentCanRemoveIt() {
        mom.setTotpSecret(encryption.encrypt(Totp.base32Encode(Totp.newSecret())));

        service.remove(family, mom.getId(), dad.getId(), "1357");

        assertThat(mom.hasAuthenticator()).isFalse();
    }

    @Test
    void aKidCannotRemoveAParentsApp() {
        mom.setTotpSecret("on");

        assertThatThrownBy(() -> service.remove(family, mom.getId(), maya.getId(), "2468"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(mom.hasAuthenticator()).isTrue();
    }
}
