package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import rs.sep.psp.dto.request.ChangePasswordRequest;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.PasswordHistory;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.PasswordHistoryRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.util.PasswordPolicy;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
    private final SessionService sessionService = mock(SessionService.class);
    private final AuditService auditService = mock(AuditService.class);
    private AuthService authService;
    private PspUser admin;

    @BeforeEach
    void setUp() throws Exception {
        authService = new AuthService(userRepository, historyRepository, passwordPolicy, passwordEncoder,
                sessionService, auditService, Clock.fixed(NOW, ZoneOffset.UTC));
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
