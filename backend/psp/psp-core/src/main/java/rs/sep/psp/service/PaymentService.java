package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.dto.request.CreatePaymentRequestDTO;
import rs.sep.psp.dto.response.CreatePaymentResponseDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentRepository;
import rs.sep.psp.util.EncryptionService;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final Duration PAYMENT_TTL = Duration.ofMinutes(15);
    private static final String CHECKOUT_URL = "http://localhost:8082/checkout.html?paymentId=";

    private final MerchantRepository merchantRepository;
    private final PaymentRepository paymentRepository;
    private final EncryptionService encryptionService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Optional<Merchant> findActiveMerchant(String merchantId) {
        if (merchantId == null) {
            return Optional.empty();
        }
        return merchantRepository.findByMerchantId(merchantId)
                .filter(merchant -> merchant.getStatus() == MerchantStatus.ACTIVE);
    }

    //uzima api key i desifruje ga
    public String secretOf(Merchant merchant) {
        return encryptionService.decrypt(merchant.getApiSecretEnc());
    }

    @Transactional
    public CreatePaymentResponseDTO create(Merchant merchant, CreatePaymentRequestDTO request) {
        Optional<Payment> existing = paymentRepository
                .findByMerchantAndMerchantOrderId(merchant, request.merchantOrderId());
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        Payment payment = Payment.builder()
                .merchant(merchant)
                .merchantOrderId(request.merchantOrderId())
                .amount(request.amount())
                .currency(request.currency())
                .merchantTimestamp(request.merchantTimestamp())
                .expiresAt(clock.instant().plus(PAYMENT_TTL))
                .build();

        return toResponse(paymentRepository.save(payment));
    }

    private CreatePaymentResponseDTO toResponse(Payment payment) {
        return new CreatePaymentResponseDTO(
                payment.getId().toString(),
                CHECKOUT_URL + payment.getId(),
                payment.getExpiresAt()
        );
    }
}