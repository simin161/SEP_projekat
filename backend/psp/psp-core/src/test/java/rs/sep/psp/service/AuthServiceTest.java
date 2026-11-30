package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final String IP = "10.0.0.1";

    private final PspUserRepository userRepository = mock(PspUserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final SessionService sessionService = mock(SessionService.class);
    private final AuditService auditService = mock(AuditService.class);
    private AuthService authService;
    private PspUser admin;

    @BeforeEach
    void setUp() throws Exception {
        authService = new AuthService(userRepository, passwordEncoder, sessionService, auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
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

    private static void setId(PspUser user, UUID id) throws Exception {
        Field field = user.getClass().getSuperclass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(user, id);
    }
}
