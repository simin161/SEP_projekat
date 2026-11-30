package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.ChangePasswordRequest;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.dto.response.MeResponse;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.PasswordHistory;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.repository.PasswordHistoryRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.util.PasswordPolicy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AuthService {

    static final int MAX_FAILED_LOGINS = 10;
    static final Duration LOCK_DURATION = Duration.ofMinutes(30);
    static final int HISTORY_SIZE = PasswordPolicy.REMEMBERED_PASSWORDS - 1;
    private static final String USER_ENTITY = "psp_user";

    private final PspUserRepository userRepository;
    private final PasswordHistoryRepository historyRepository;
    private final PasswordPolicy passwordPolicy;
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

    @Transactional
    public LoginResponse changePassword(CurrentUser currentUser, ChangePasswordRequest request, String sourceIp) {
        if (currentUser.scope() != SessionScope.PASSWORD_CHANGE && currentUser.scope() != SessionScope.FULL) {
            throw new ForbiddenException("auth.wrongStep", "Finish signing in before changing the password");
        }
        PspUser user = userRepository.findById(currentUser.userId())
                .orElseThrow(() -> new NotFoundException("user"));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            auditPasswordChangeFailure(user.getId(), sourceIp, "password.currentIncorrect");
            throw new ValidationException("password.currentIncorrect", "Current password is incorrect");
        }

        List<PasswordHistory> history = historyRepository.findByUser_IdOrderByCreatedAtDesc(user.getId());
        List<String> recentHashes = Stream.concat(
                Stream.of(user.getPasswordHash()),
                history.stream().limit(HISTORY_SIZE).map(PasswordHistory::getPasswordHash)).toList();
        try {
            passwordPolicy.validate(request.newPassword(), recentHashes);
        } catch (ValidationException e) {
            auditPasswordChangeFailure(user.getId(), sourceIp, e.getCode());
            throw e;
        }

        historyRepository.save(PasswordHistory.builder().user(user).passwordHash(user.getPasswordHash()).build());
        if (history.size() > HISTORY_SIZE - 1) {
            historyRepository.deleteAll(history.subList(HISTORY_SIZE - 1, history.size()));
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);

        sessionService.delete(currentUser.sessionKey());
        SessionScope next = currentUser.scope() == SessionScope.FULL ? SessionScope.FULL : nextScope(user);
        String token = sessionService.create(new SessionData(user.getId(), user.getRole(), currentUser.merchantId(), next));
        auditService.log(user.getId(), ActorType.USER, AuditAction.PASSWORD_CHANGED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, Map.of("next", next.name()));
        return new LoginResponse(token, next);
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

    private void auditPasswordChangeFailure(UUID userId, String sourceIp, String reason) {
        auditService.log(userId, ActorType.USER, AuditAction.PASSWORD_CHANGE_FAILED, USER_ENTITY, userId.toString(),
                AuditResult.FAILURE, sourceIp, Map.of("reason", reason));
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
