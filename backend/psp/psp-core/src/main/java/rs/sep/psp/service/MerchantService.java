package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.CreateMerchantRequest;
import rs.sep.psp.dto.request.MerchantSettingsRequest;
import rs.sep.psp.dto.response.ApiKeyResponse;
import rs.sep.psp.dto.response.CreateMerchantResponse;
import rs.sep.psp.dto.response.MerchantResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.util.EncryptionService;
import rs.sep.psp.util.TokenGenerator;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MerchantService {

    private static final String MERCHANT_ENTITY = "merchant";

    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final TokenGenerator tokenGenerator;
    private final EncryptionService encryptionService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional
    public CreateMerchantResponse create(CreateMerchantRequest request, CurrentUser actor, String sourceIp) {
        String adminEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.findByEmail(adminEmail).isPresent()) {
            throw new ConflictException("user.emailTaken", "A user with this email already exists");
        }

        String apiSecret = tokenGenerator.apiSecret();
        Merchant merchant = merchantRepository.saveAndFlush(Merchant.builder()
                .merchantId(tokenGenerator.merchantId())
                .name(request.name().trim())
                .apiSecretEnc(encryptionService.encrypt(apiSecret))
                .webhookUrl(request.webhookUrl())
                .successUrl(request.successUrl())
                .failedUrl(request.failedUrl())
                .errorUrl(request.errorUrl())
                .build());

        String temporaryPassword = tokenGenerator.temporaryPassword();
        PspUser admin = userRepository.save(PspUser.builder()
                .merchant(merchant)
                .email(adminEmail)
                .passwordHash(passwordEncoder.encode(temporaryPassword))
                .role(Role.MERCHANT_ADMIN)
                .build());

        auditService.log(actor.userId(), ActorType.USER, AuditAction.MERCHANT_CREATED, MERCHANT_ENTITY,
                merchant.getId().toString(), AuditResult.SUCCESS, sourceIp,
                Map.of("merchantId", merchant.getMerchantId(), "adminUserId", admin.getId().toString()));
        return new CreateMerchantResponse(MerchantResponse.from(merchant), apiSecret, adminEmail, temporaryPassword);
    }

    @Transactional(readOnly = true)
    public List<MerchantResponse> list() {
        return merchantRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(MerchantResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public MerchantResponse get(UUID id) {
        return MerchantResponse.from(load(id));
    }

    @Transactional
    public MerchantResponse setStatus(UUID id, MerchantStatus status, CurrentUser actor, String sourceIp) {
        Merchant merchant = load(id);
        MerchantStatus previous = merchant.getStatus();
        if (previous != status) {
            merchant.setStatus(status);
            auditService.log(actor.userId(), ActorType.USER, AuditAction.MERCHANT_STATUS_CHANGED, MERCHANT_ENTITY,
                    id.toString(), AuditResult.SUCCESS, sourceIp, Map.of("from", previous.name(), "to", status.name()));
        }
        return MerchantResponse.from(merchant);
    }

    @Transactional(readOnly = true)
    public MerchantResponse profile(UUID merchantId) {
        return MerchantResponse.from(loadNotSuspended(merchantId));
    }

    @Transactional
    public MerchantResponse updateSettings(UUID merchantId, MerchantSettingsRequest request, CurrentUser actor,
                                           String sourceIp) {
        Merchant merchant = loadNotSuspended(merchantId);
        merchant.setWebhookUrl(request.webhookUrl());
        merchant.setSuccessUrl(request.successUrl());
        merchant.setFailedUrl(request.failedUrl());
        merchant.setErrorUrl(request.errorUrl());
        auditService.log(actor.userId(), ActorType.USER, AuditAction.MERCHANT_SETTINGS_UPDATED, MERCHANT_ENTITY,
                merchantId.toString(), AuditResult.SUCCESS, sourceIp, null);
        return MerchantResponse.from(merchant);
    }

    @Transactional
    public ApiKeyResponse rotateApiKey(UUID merchantId, CurrentUser actor, String sourceIp) {
        Merchant merchant = merchantRepository.findByIdForUpdate(merchantId)
                .orElseThrow(() -> new NotFoundException(MERCHANT_ENTITY));
        requireNotSuspended(merchant);
        String apiSecret = tokenGenerator.apiSecret();
        merchant.setApiSecretEnc(encryptionService.encrypt(apiSecret));
        auditService.log(actor.userId(), ActorType.USER, AuditAction.API_KEY_ROTATED, MERCHANT_ENTITY,
                merchantId.toString(), AuditResult.SUCCESS, sourceIp, null);
        return new ApiKeyResponse(merchant.getMerchantId(), apiSecret);
    }

    private Merchant loadNotSuspended(UUID id) {
        Merchant merchant = load(id);
        requireNotSuspended(merchant);
        return merchant;
    }

    private static void requireNotSuspended(Merchant merchant) {
        if (merchant.getStatus() == MerchantStatus.SUSPENDED) {
            throw ForbiddenException.merchantSuspended();
        }
    }

    private Merchant load(UUID id) {
        return merchantRepository.findById(id).orElseThrow(() -> new NotFoundException(MERCHANT_ENTITY));
    }
}
