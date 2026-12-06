package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.response.MerchantMethodResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.security.CurrentUser;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MerchantMethodService {

    private static final String ENTITY = "merchant_method";

    private final MerchantRepository merchantRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final MerchantMethodRepository merchantMethodRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<MerchantMethodResponse> listForMerchant(UUID merchantId) {
        loadMerchant(merchantId);
        return list(merchantId);
    }

    @Transactional(readOnly = true)
    public List<MerchantMethodResponse> listOwn(UUID merchantId) {
        requireNotSuspended(loadMerchant(merchantId));
        return list(merchantId);
    }

    @Transactional(readOnly = true)
    public List<MerchantMethodResponse> getActiveMethods(UUID merchantId) {
        return merchantMethodRepository.findUsable(merchantId, PluginStatus.ACTIVE).stream()
                .map(settings -> MerchantMethodResponse.of(settings.getMethod(), settings))
                .toList();
    }

    @Transactional
    public MerchantMethodResponse setProviderMerchantId(UUID merchantId, String methodCode, String providerMerchantId,
                                                        CurrentUser actor, String sourceIp) {
        Merchant merchant = loadMerchant(merchantId);
        PaymentMethod method = loadMethod(methodCode);
        MerchantMethodId id = new MerchantMethodId(merchantId, method.getId());
        MerchantMethod settings = merchantMethodRepository.findById(id).orElse(null);
        boolean created = settings == null;
        if (created) {
            settings = MerchantMethod.builder().id(id).merchant(merchant).method(method).build();
        }
        settings.setProviderMerchantId(providerMerchantId.trim());
        merchantMethodRepository.save(settings);

        Map<String, Object> details = new HashMap<>();
        details.put("method", method.getCode());
        details.put("providerMerchantId", settings.getProviderMerchantId());
        details.put("created", created);
        auditService.log(actor.userId(), ActorType.USER, AuditAction.MERCHANT_METHOD_PROVIDER_SET, ENTITY,
                merchantId + ":" + method.getCode(), AuditResult.SUCCESS, sourceIp, details);
        return MerchantMethodResponse.of(method, settings);
    }

    @Transactional
    public MerchantMethodResponse setActive(UUID merchantId, String methodCode, boolean active, CurrentUser actor,
                                            String sourceIp) {
        Merchant merchant = merchantRepository.findByIdForUpdate(merchantId)
                .orElseThrow(() -> new NotFoundException("merchant"));
        requireNotSuspended(merchant);
        PaymentMethod method = loadMethod(methodCode);
        MerchantMethod settings = merchantMethodRepository.findById(new MerchantMethodId(merchantId, method.getId()))
                .orElse(null);
        boolean currentlyActive = settings != null && settings.isActive();
        if (currentlyActive == active) {
            return MerchantMethodResponse.of(method, settings);
        }

        if (active) {
            if (!method.isActive() || method.getPlugin().getStatus() != PluginStatus.ACTIVE) {
                throw new ConflictException("method.unavailable", "This payment method is currently unavailable");
            }
            if (settings == null || settings.getProviderMerchantId() == null) {
                throw new ConflictException("method.notConfigured",
                        "The PSP has not configured this payment method for your account yet");
            }
        } else if (merchantMethodRepository.countActive(merchantId) <= 1) {
            throw new ConflictException("method.lastActive", "At least one payment method must stay active");
        }

        settings.setActive(active);
        auditService.log(actor.userId(), ActorType.USER,
                active ? AuditAction.MERCHANT_METHOD_ACTIVATED : AuditAction.MERCHANT_METHOD_DEACTIVATED, ENTITY,
                merchantId + ":" + method.getCode(), AuditResult.SUCCESS, sourceIp, Map.of("method", method.getCode()));
        return MerchantMethodResponse.of(method, settings);
    }

    private List<MerchantMethodResponse> list(UUID merchantId) {
        Map<UUID, MerchantMethod> settings = merchantMethodRepository.findAllByMerchant(merchantId).stream()
                .collect(Collectors.toMap(mm -> mm.getId().getMethodId(), Function.identity()));
        return paymentMethodRepository.findAllByOrderByCodeAsc().stream()
                .map(method -> MerchantMethodResponse.of(method, settings.get(method.getId())))
                .toList();
    }

    private Merchant loadMerchant(UUID merchantId) {
        return merchantRepository.findById(merchantId).orElseThrow(() -> new NotFoundException("merchant"));
    }

    private PaymentMethod loadMethod(String code) {
        return paymentMethodRepository.findByCode(code.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("paymentMethod"));
    }

    private static void requireNotSuspended(Merchant merchant) {
        if (merchant.getStatus() == MerchantStatus.SUSPENDED) {
            throw ForbiddenException.merchantSuspended();
        }
    }
}
