package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.ChangePasswordRequest;
import rs.sep.psp.dto.request.LoginRequest;
import rs.sep.psp.dto.request.MfaCodeRequest;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.dto.response.MeResponse;
import rs.sep.psp.dto.response.MfaSetupResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.PasswordHistory;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.repository.PasswordHistoryRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionData;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.util.EncryptionService;
import rs.sep.psp.util.PasswordPolicy;
import rs.sep.psp.util.TotpService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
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
    private final TotpService totpService;
    private final EncryptionService encryptionService;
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
            registerFailedAttempt(user.getId(), now, sourceIp, "BAD_PASSWORD");
            throw new InvalidCredentialsException();
        }

        if (user.getMerchant() != null && user.getMerchant().getStatus() == MerchantStatus.SUSPENDED) {
            auditFailure(user.getId(), sourceIp, "MERCHANT_SUSPENDED");
            throw new ForbiddenException("auth.merchantSuspended", "This merchant account is suspended");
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
        requireScope(currentUser, SessionScope.PASSWORD_CHANGE, SessionScope.FULL);
        PspUser user = loadUser(currentUser);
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

        SessionScope next = currentUser.scope() == SessionScope.FULL ? SessionScope.FULL : nextScope(user);
        auditService.log(user.getId(), ActorType.USER, AuditAction.PASSWORD_CHANGED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, Map.of("next", next.name()));
        return rotateSession(currentUser, next);
    }

    @Transactional
    public MfaSetupResponse mfaSetup(CurrentUser currentUser, String sourceIp) {
        requireScope(currentUser, SessionScope.MFA_SETUP);
        PspUser user = loadUser(currentUser);
        String secret = totpService.generateSecret();
        user.setMfaSecretEnc(encryptionService.encrypt(secret));
        auditService.log(user.getId(), ActorType.USER, AuditAction.MFA_SETUP_STARTED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, null);
        return new MfaSetupResponse(secret, totpService.otpauthUri(user.getEmail(), secret));
    }

    @Transactional
    public LoginResponse mfaConfirm(CurrentUser currentUser, MfaCodeRequest request, String sourceIp) {
        requireScope(currentUser, SessionScope.MFA_SETUP);
        PspUser user = loadUser(currentUser);
        if (user.getMfaSecretEnc() == null) {
            throw new ConflictException("mfa.setupNotStarted", "Start MFA setup first");
        }
        OptionalLong step = totpService.verify(encryptionService.decrypt(user.getMfaSecretEnc()), request.code());
        if (step.isEmpty()) {
            auditService.log(user.getId(), ActorType.USER, AuditAction.MFA_CONFIRM_FAILED, USER_ENTITY,
                    user.getId().toString(), AuditResult.FAILURE, sourceIp, null);
            throw new ValidationException("mfa.invalidCode", "The code is not valid");
        }
        user.setLastTotpStep(step.getAsLong());
        user.setMfaEnabled(true);
        auditService.log(user.getId(), ActorType.USER, AuditAction.MFA_ENABLED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, null);
        return rotateSession(currentUser, SessionScope.FULL);
    }

    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public LoginResponse loginMfa(CurrentUser currentUser, MfaCodeRequest request, String sourceIp) {
        requireScope(currentUser, SessionScope.MFA_PENDING);
        PspUser user = loadUser(currentUser);
        Instant now = Instant.now(clock);
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            auditFailure(user.getId(), sourceIp, "LOCKED");
            sessionService.delete(currentUser.sessionKey());
            throw invalidCode();
        }
        OptionalLong step = totpService.verify(encryptionService.decrypt(user.getMfaSecretEnc()), request.code());
        if (step.isEmpty()) {
            registerFailedAttempt(user.getId(), now, sourceIp, "BAD_TOTP");
            throw invalidCode();
        }
        if (userRepository.claimTotpStep(user.getId(), step.getAsLong()) == 0) {
            registerFailedAttempt(user.getId(), now, sourceIp, "REPLAYED_TOTP");
            throw invalidCode();
        }

        userRepository.resetFailedLogins(user.getId());
        auditService.log(user.getId(), ActorType.USER, AuditAction.LOGIN_SUCCEEDED, USER_ENTITY,
                user.getId().toString(), AuditResult.SUCCESS, sourceIp, Map.of("scope", SessionScope.FULL.name()));
        return rotateSession(currentUser, SessionScope.FULL);
    }

    public void logout(CurrentUser currentUser, String sourceIp) {
        sessionService.delete(currentUser.sessionKey());
        auditService.log(currentUser.userId(), ActorType.USER, AuditAction.LOGOUT, USER_ENTITY,
                currentUser.userId().toString(), AuditResult.SUCCESS, sourceIp, null);
    }

    @Transactional(readOnly = true)
    public MeResponse me(CurrentUser currentUser) {
        PspUser user = loadUser(currentUser);
        return new MeResponse(user.getId(), user.getEmail(), user.getRole(), currentUser.merchantId(),
                currentUser.scope(), user.isMfaEnabled());
    }

    private PspUser loadUser(CurrentUser currentUser) {
        return userRepository.findById(currentUser.userId()).orElseThrow(() -> new NotFoundException("user"));
    }

    private static void requireScope(CurrentUser currentUser, SessionScope... allowed) {
        if (!Set.of(allowed).contains(currentUser.scope())) {
            throw new ForbiddenException("auth.wrongStep", "This sign-in step is not available now");
        }
    }

    private LoginResponse rotateSession(CurrentUser currentUser, SessionScope next) {
        sessionService.delete(currentUser.sessionKey());
        String token = sessionService.create(
                new SessionData(currentUser.userId(), currentUser.role(), currentUser.merchantId(), next));
        return new LoginResponse(token, next);
    }

    private static InvalidCredentialsException invalidCode() {
        return new InvalidCredentialsException("auth.invalidCode", "The code is not valid");
    }

    private void registerFailedAttempt(UUID userId, Instant now, String sourceIp, String reason) {
        userRepository.incrementFailedLogins(userId);
        auditFailure(userId, sourceIp, reason);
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
