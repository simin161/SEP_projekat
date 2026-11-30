package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.dto.response.MeResponse;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    static final int MAX_FAILED_LOGINS = 10;
    static final Duration LOCK_DURATION = Duration.ofMinutes(30);
    private static final String USER_ENTITY = "psp_user";

    private final PspUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final AuditService auditService;
    private final Clock clock;

    private volatile String dummyHash;

    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public LoginResponse login(LoginRequest request, String sourceIp) {
        PspUser user = userRepository.findByEmail(normalize(request.email())).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash());
            auditFailure(null, sourceIp, "UNKNOWN_USER");
            throw new InvalidCredentialsException();
        }

        Instant now = Instant.now(clock);
        boolean passwordMatches = passwordEncoder.matches(request.password(), user.getPasswordHash());
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            auditFailure(user.getId(), sourceIp, "LOCKED");
            throw new InvalidCredentialsException();
        }
        if (!passwordMatches) {
            registerFailedAttempt(user.getId(), now, sourceIp);
            throw new InvalidCredentialsException();
        }

        userRepository.resetFailedLogins(user.getId());
        SessionScope scope = nextScope(user);
        UUID merchantId = user.getMerchant() == null ? null : user.getMerchant().getId();
        String token = sessionService.create(new SessionData(user.getId(), user.getRole(), merchantId, scope));
        auditService.log(user.getId(), ActorType.USER, AuditAction.LOGIN_SUCCEEDED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, Map.of("scope", scope.name()));
        return new LoginResponse(token, scope);
    }

    public void logout(CurrentUser currentUser, String sourceIp) {
        sessionService.delete(currentUser.sessionKey());
        auditService.log(currentUser.userId(), ActorType.USER, AuditAction.LOGOUT, USER_ENTITY,
                currentUser.userId().toString(), AuditResult.SUCCESS, sourceIp, null);
    }

    @Transactional(readOnly = true)
    public MeResponse me(CurrentUser currentUser) {
        PspUser user = userRepository.findById(currentUser.userId())
                .orElseThrow(() -> new NotFoundException("user"));
        return new MeResponse(user.getId(), user.getEmail(), user.getRole(), currentUser.merchantId(),
                currentUser.scope(), user.isMfaEnabled());
    }

    private void registerFailedAttempt(UUID userId, Instant now, String sourceIp) {
        userRepository.incrementFailedLogins(userId);
        auditFailure(userId, sourceIp, "BAD_PASSWORD");
        if (userRepository.lockIfTooManyFailures(userId, MAX_FAILED_LOGINS, now.plus(LOCK_DURATION)) == 1) {
            auditService.log(userId, ActorType.SERVICE, AuditAction.ACCOUNT_LOCKED, USER_ENTITY, userId.toString(),
                    AuditResult.SUCCESS, sourceIp, Map.of("lockedForMinutes", LOCK_DURATION.toMinutes()));
        }
    }

    private void auditFailure(UUID userId, String sourceIp, String reason) {
        auditService.log(userId, ActorType.USER, AuditAction.LOGIN_FAILED, USER_ENTITY,
                userId == null ? null : userId.toString(), AuditResult.FAILURE, sourceIp, Map.of("reason", reason));
    }

    private static SessionScope nextScope(PspUser user) {
        if (user.isMustChangePassword()) {
            return SessionScope.PASSWORD_CHANGE;
        }
        return user.isMfaEnabled() ? SessionScope.MFA_PENDING : SessionScope.MFA_SETUP;
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
        }
        return dummyHash;
    }
}
