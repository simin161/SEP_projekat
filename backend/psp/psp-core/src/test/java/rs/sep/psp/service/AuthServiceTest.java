package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import rs.sep.psp.dto.request.ChangePasswordRequest;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.request.MfaCodeRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.dto.response.MfaSetupResponse;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.PasswordHistory;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.PasswordHistoryRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.util.EncryptionService;
import rs.sep.psp.util.PasswordPolicy;
import rs.sep.psp.util.TotpService;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final String IP = "10.0.0.1";

    private final PspUserRepository userRepository = mock(PspUserRepository.class);
    private final PasswordHistoryRepository historyRepository = mock(PasswordHistoryRepository.class);
    private final PasswordPolicy passwordPolicy = mock(PasswordPolicy.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final TotpService totpService = mock(TotpService.class);
    private final EncryptionService encryptionService = mock(EncryptionService.class);
    private final SessionService sessionService = mock(SessionService.class);
    private final AuditService auditService = mock(AuditService.class);
    private AuthService authService;
    private PspUser admin;

    @BeforeEach
    void setUp() throws Exception {
        authService = new AuthService(userRepository, historyRepository, passwordPolicy, passwordEncoder,
                totpService, encryptionService, sessionService, auditService, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = PspUser.builder().email("admin@psp.local").passwordHash("hash").role(Role.SUPER_ADMIN).build();
        setId(admin, UUID.randomUUID());
        given(passwordEncoder.encode(anyString())).willReturn("dummy");
        given(userRepository.findByEmail("admin@psp.local")).willReturn(Optional.of(admin));
        given(sessionService.create(any())).willReturn("token");
    }

    @Test
    void unknownEmailIsRejectedLikeAWrongPassword() {
        given(userRepository.findByEmail("nobody@psp.local")).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@psp.local", "x"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(passwordEncoder).matches(eq("x"), eq("dummy"));
        verify(auditService).log(isNull(), any(), eq(AuditAction.LOGIN_FAILED), any(), isNull(), any(), eq(IP), any());
    }

    @Test
    void wrongPasswordIsCountedAndRejected() {
        given(passwordEncoder.matches("wrong", "hash")).willReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@psp.local", "wrong"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(userRepository).incrementFailedLogins(admin.getId());
        verify(userRepository).lockIfTooManyFailures(admin.getId(), AuthService.MAX_FAILED_LOGINS,
                NOW.plus(AuthService.LOCK_DURATION));
        verify(sessionService, never()).create(any());
    }

    @Test
    void tenthWrongPasswordLocksTheAccountAndAuditsIt() {
        given(passwordEncoder.matches("wrong", "hash")).willReturn(false);
        given(userRepository.lockIfTooManyFailures(any(), eq(10), any())).willReturn(1);

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@psp.local", "wrong"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(auditService).log(eq(admin.getId()), any(), eq(AuditAction.ACCOUNT_LOCKED), any(), any(), any(),
                eq(IP), any());
    }

    @Test
    void lockedAccountIsRejectedEvenWithTheRightPassword() {
        admin.setLockedUntil(NOW.plusSeconds(60));
        given(passwordEncoder.matches("right", "hash")).willReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@psp.local", "right"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(sessionService, never()).create(any());
        verify(userRepository, never()).incrementFailedLogins(any());
    }

    @Test
    void expiredLockNoLongerBlocks() {
        admin.setLockedUntil(NOW.minusSeconds(1));
        admin.setMustChangePassword(false);
        given(passwordEncoder.matches("right", "hash")).willReturn(true);

        assertThat(authService.login(new LoginRequest("admin@psp.local", "right"), IP).next())
                .isEqualTo(SessionScope.MFA_SETUP);
    }

    @Test
    void temporaryPasswordGivesOnlyAPasswordChangeSession() {
        given(passwordEncoder.matches("right", "hash")).willReturn(true);

        LoginResponse response = authService.login(new LoginRequest(" Admin@PSP.local ", "right"), IP);

        assertThat(response).isEqualTo(new LoginResponse("token", SessionScope.PASSWORD_CHANGE));
        verify(userRepository).resetFailedLogins(admin.getId());
        verify(sessionService).create(new SessionData(admin.getId(), Role.SUPER_ADMIN, null, SessionScope.PASSWORD_CHANGE));
    }

    @Test
    void userWithMfaGetsAnMfaPendingSession() {
        admin.setMustChangePassword(false);
        admin.setMfaEnabled(true);
        given(passwordEncoder.matches("right", "hash")).willReturn(true);

        assertThat(authService.login(new LoginRequest("admin@psp.local", "right"), IP).next())
                .isEqualTo(SessionScope.MFA_PENDING);
    }

    @Test
    void suspendedMerchantAdminCannotLogInEvenWithTheRightPassword() {
        PspUser merchantAdmin = PspUser.builder().email("shop@example.com").passwordHash("hash")
                .role(Role.MERCHANT_ADMIN).merchant(Merchant.builder().status(MerchantStatus.SUSPENDED).build()).build();
        given(userRepository.findByEmail("shop@example.com")).willReturn(Optional.of(merchantAdmin));
        given(passwordEncoder.matches("right", "hash")).willReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("shop@example.com", "right"), IP))
                .isInstanceOf(ForbiddenException.class)
                .hasFieldOrPropertyWithValue("code", "auth.merchantSuspended");
        verify(sessionService, never()).create(any());
    }

    @Test
    void passwordCannotBeChangedHalfwayThroughMfa() {
        CurrentUser user = session(SessionScope.MFA_PENDING);

        assertThatThrownBy(() -> authService.changePassword(user, new ChangePasswordRequest("a", "b"), IP))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void wrongCurrentPasswordIsRejectedAndAudited() {
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("wrong", "hash")).willReturn(false);

        assertThatThrownBy(() -> authService.changePassword(session(SessionScope.PASSWORD_CHANGE),
                new ChangePasswordRequest("wrong", "newPassword123"), IP))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("code", "password.currentIncorrect");
        verify(auditService).log(eq(admin.getId()), any(), eq(AuditAction.PASSWORD_CHANGE_FAILED), any(), any(),
                any(), eq(IP), any());
    }

    @Test
    void policyViolationIsAuditedAndNothingIsSaved() {
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("ChangeMe12345", "hash")).willReturn(true);
        willThrow(new ValidationException("password.tooShort", "short"))
                .given(passwordPolicy).validate(eq("short1"), any());

        assertThatThrownBy(() -> authService.changePassword(session(SessionScope.PASSWORD_CHANGE),
                new ChangePasswordRequest("ChangeMe12345", "short1"), IP))
                .isInstanceOf(ValidationException.class);
        verify(historyRepository, never()).save(any());
        assertThat(admin.getPasswordHash()).isEqualTo("hash");
    }

    @Test
    void successfulChangeStoresHistoryAndRotatesTheSession() {
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("ChangeMe12345", "hash")).willReturn(true);
        given(passwordEncoder.encode("newPassword123")).willReturn("new-hash");
        PasswordHistory newest = history("h1");
        PasswordHistory middle = history("h2");
        PasswordHistory oldest = history("h3");
        given(historyRepository.findByUser_IdOrderByCreatedAtDesc(admin.getId()))
                .willReturn(List.of(newest, middle, oldest));

        LoginResponse response = authService.changePassword(session(SessionScope.PASSWORD_CHANGE),
                new ChangePasswordRequest("ChangeMe12345", "newPassword123"), IP);

        assertThat(response).isEqualTo(new LoginResponse("token", SessionScope.MFA_SETUP));
        verify(passwordPolicy).validate("newPassword123", List.of("hash", "h1", "h2", "h3"));
        verify(historyRepository).deleteAll(List.of(oldest));
        assertThat(admin.getPasswordHash()).isEqualTo("new-hash");
        assertThat(admin.isMustChangePassword()).isFalse();
        verify(sessionService).delete("psp:session:old");
        verify(sessionService).create(new SessionData(admin.getId(), Role.SUPER_ADMIN, null, SessionScope.MFA_SETUP));
    }

    @Test
    void voluntaryChangeKeepsAFullSession() {
        admin.setMustChangePassword(false);
        admin.setMfaEnabled(true);
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("oldPassword123", "hash")).willReturn(true);
        given(passwordEncoder.encode(any())).willReturn("new-hash");

        LoginResponse response = authService.changePassword(session(SessionScope.FULL),
                new ChangePasswordRequest("oldPassword123", "newPassword123"), IP);

        assertThat(response.next()).isEqualTo(SessionScope.FULL);
    }

    @Test
    void mfaSetupStoresTheSecretEncryptedAndReturnsTheUri() {
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(totpService.generateSecret()).willReturn("SECRET");
        given(totpService.otpauthUri("admin@psp.local", "SECRET")).willReturn("otpauth://uri");
        given(encryptionService.encrypt("SECRET")).willReturn(new byte[]{1, 2, 3});

        MfaSetupResponse response = authService.mfaSetup(session(SessionScope.MFA_SETUP), IP);

        assertThat(response).isEqualTo(new MfaSetupResponse("SECRET", "otpauth://uri"));
        assertThat(admin.getMfaSecretEnc()).containsExactly(1, 2, 3);
        assertThat(admin.isMfaEnabled()).isFalse();
    }

    @Test
    void mfaSetupIsOnlyForTheSetupStep() {
        assertThatThrownBy(() -> authService.mfaSetup(session(SessionScope.FULL), IP))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void validConfirmationEnablesMfaAndGivesAFullSession() {
        givenMfaSecret();
        given(totpService.verify("SECRET", "123456")).willReturn(OptionalLong.of(42));

        LoginResponse response = authService.mfaConfirm(session(SessionScope.MFA_SETUP), new MfaCodeRequest("123456"), IP);

        assertThat(response.next()).isEqualTo(SessionScope.FULL);
        assertThat(admin.isMfaEnabled()).isTrue();
        assertThat(admin.getLastTotpStep()).isEqualTo(42);
        verify(sessionService).delete("psp:session:old");
    }

    @Test
    void wrongConfirmationCodeLeavesMfaDisabled() {
        givenMfaSecret();
        given(totpService.verify("SECRET", "000000")).willReturn(OptionalLong.empty());

        assertThatThrownBy(() -> authService.mfaConfirm(session(SessionScope.MFA_SETUP),
                new MfaCodeRequest("000000"), IP))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("code", "mfa.invalidCode");
        assertThat(admin.isMfaEnabled()).isFalse();
        verify(sessionService, never()).create(any());
    }

    @Test
    void validLoginCodeGivesAFullSession() {
        givenMfaSecret();
        given(totpService.verify("SECRET", "123456")).willReturn(OptionalLong.of(42));
        given(userRepository.claimTotpStep(admin.getId(), 42)).willReturn(1);

        LoginResponse response = authService.loginMfa(session(SessionScope.MFA_PENDING), new MfaCodeRequest("123456"), IP);

        assertThat(response).isEqualTo(new LoginResponse("token", SessionScope.FULL));
        verify(userRepository).resetFailedLogins(admin.getId());
        verify(sessionService).create(new SessionData(admin.getId(), Role.SUPER_ADMIN, null, SessionScope.FULL));
    }

    @Test
    void replayedLoginCodeIsRejectedAndCounted() {
        givenMfaSecret();
        given(totpService.verify("SECRET", "123456")).willReturn(OptionalLong.of(42));
        given(userRepository.claimTotpStep(admin.getId(), 42)).willReturn(0);

        assertThatThrownBy(() -> authService.loginMfa(session(SessionScope.MFA_PENDING),
                new MfaCodeRequest("123456"), IP))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasFieldOrPropertyWithValue("code", "auth.invalidCode");
        verify(userRepository).incrementFailedLogins(admin.getId());
        verify(sessionService, never()).create(any());
    }

    @Test
    void wrongLoginCodeCountsAsAFailedLogin() {
        givenMfaSecret();
        given(totpService.verify("SECRET", "000000")).willReturn(OptionalLong.empty());

        assertThatThrownBy(() -> authService.loginMfa(session(SessionScope.MFA_PENDING),
                new MfaCodeRequest("000000"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(userRepository).incrementFailedLogins(admin.getId());
        verify(userRepository, never()).claimTotpStep(any(), anyLong());
    }

    @Test
    void lockedAccountCannotFinishMfaAndLosesTheSession() {
        givenMfaSecret();
        admin.setLockedUntil(NOW.plusSeconds(60));

        assertThatThrownBy(() -> authService.loginMfa(session(SessionScope.MFA_PENDING),
                new MfaCodeRequest("123456"), IP))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(sessionService).delete("psp:session:old");
        verify(totpService, never()).verify(any(), any());
    }

    @Test
    void loginCodeIsOnlyForTheMfaPendingStep() {
        assertThatThrownBy(() -> authService.loginMfa(session(SessionScope.MFA_SETUP), new MfaCodeRequest("123456"), IP))
                .isInstanceOf(ForbiddenException.class);
    }

    private void givenMfaSecret() {
        admin.setMfaSecretEnc(new byte[]{9});
        given(userRepository.findById(admin.getId())).willReturn(Optional.of(admin));
        given(encryptionService.decrypt(any())).willReturn("SECRET");
    }

    private PasswordHistory history(String hash) {
        return PasswordHistory.builder().user(admin).passwordHash(hash).build();
    }

    private CurrentUser session(SessionScope scope) {
        return new CurrentUser(admin.getId(), Role.SUPER_ADMIN, null, scope, "psp:session:old");
    }

    private static void setId(PspUser user, UUID id) throws Exception {
        Field field = user.getClass().getSuperclass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(user, id);
    }
}
