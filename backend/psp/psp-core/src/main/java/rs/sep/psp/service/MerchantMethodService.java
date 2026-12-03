package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.response.MerchantMethodResponse;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.enums.ActorType;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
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

    private final MerchantRepository merchantRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final MerchantMethodRepository merchantMethodRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<MerchantMethodResponse> listForMerchant(UUID merchantId) {
        loadMerchant(merchantId);
        Map<UUID, MerchantMethod> settings = merchantMethodRepository.findAllByMerchant(merchantId).stream()
                .collect(Collectors.toMap(mm -> mm.getId().getMethodId(), Function.identity()));
        return paymentMethodRepository.findAllByOrderByCodeAsc().stream()
                .map(method -> MerchantMethodResponse.of(method, settings.get(method.getId())))
                .toList();
    }

    @Transactional
    public MerchantMethodResponse setProviderMerchantId(UUID merchantId, String methodCode, String providerMerchantId,
                                                        CurrentUser actor, String sourceIp) {
        Merchant merchant = loadMerchant(merchantId);
        PaymentMethod method = paymentMethodRepository.findByCode(methodCode.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("paymentMethod"));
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
        auditService.log(actor.userId(), ActorType.USER, AuditAction.MERCHANT_METHOD_PROVIDER_SET, "merchant_method",
                merchantId + ":" + method.getCode(), AuditResult.SUCCESS, sourceIp, details);
        return MerchantMethodResponse.of(method, settings);
    }

    private Merchant loadMerchant(UUID merchantId) {
        return merchantRepository.findById(merchantId).orElseThrow(() -> new NotFoundException("merchant"));
    }
}
