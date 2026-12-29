package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.client.PluginClient;
import rs.sep.psp.dto.request.AttemptResultDTO;
import rs.sep.psp.dto.request.CreatePaymentRequestDTO;
import rs.sep.psp.dto.request.PluginAttemptRequestDTO;
import rs.sep.psp.dto.response.CheckoutMethodDTO;
import rs.sep.psp.dto.response.CheckoutResponseDTO;
import rs.sep.psp.dto.response.CreatePaymentResponseDTO;
import rs.sep.psp.dto.response.PaymentStatusResponseDTO;
import rs.sep.psp.dto.response.PluginAttemptResponseDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.PaymentAttempt;
import rs.sep.psp.model.enums.AttemptStatus;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.PaymentStatus;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentAttemptRepository;
import rs.sep.psp.repository.PaymentRepository;
import rs.sep.psp.util.EncryptionService;
import rs.sep.psp.webhook.WebhookOutbox;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final Duration PAYMENT_TTL = Duration.ofMinutes(15);

    private final MerchantRepository merchantRepository;
    private final PaymentRepository paymentRepository;
    private final EncryptionService encryptionService;
    private final MerchantMethodRepository merchantMethodRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final PluginClient pluginClient;
    private final WebhookOutbox webhookOutbox;
    private final Clock clock;
    @Value("${sep.public-url}")
    private String publicUrl;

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

    @Transactional(readOnly = true)
    public Optional<PaymentStatusResponseDTO> findStatus(Merchant merchant, String merchantOrderId) {
        return paymentRepository.findByMerchantAndMerchantOrderId(merchant, merchantOrderId)
                .map(payment -> new PaymentStatusResponseDTO(
                        payment.getId().toString(),
                        payment.getMerchantOrderId(),
                        payment.getStatus().name(),
                        payment.getAmount().toPlainString(),
                        payment.getCurrency(),
                        payment.getGlobalTransactionId(),
                        payment.getExpiresAt()));
    }

    @Transactional(readOnly = true)
    public Optional<CheckoutResponseDTO> getCheckout(UUID paymentId) {
        Optional<Payment> found = paymentRepository.findById(paymentId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Payment payment = found.get();

        List<CheckoutMethodDTO> methods = new ArrayList<>();
        for (MerchantMethod mm : merchantMethodRepository.findUsable(payment.getMerchant().getId(), PluginStatus.ACTIVE)) {
            methods.add(new CheckoutMethodDTO(mm.getMethod().getCode(), mm.getMethod().getName()));
        }

        String lastAttemptStatus = paymentAttemptRepository
                .findFirstByPaymentIdOrderByCreatedAtDesc(payment.getId())
                .map(a -> a.getStatus().name())
                .orElse(null);

        return Optional.of(new CheckoutResponseDTO(
                payment.getId().toString(),
                payment.getAmount().toPlainString(),
                payment.getCurrency(),
                payment.getStatus().name(),
                payment.getExpiresAt(),
                methods,
                lastAttemptStatus,
                payment.getMerchant().getSuccessUrl(),
                payment.getMerchant().getFailedUrl()
        ));
    }

    @Transactional
    public Optional<PaymentAttempt> startAttempt(UUID paymentId, String method) {
        Optional<Payment> found = paymentRepository.findById(paymentId);
        if (found.isEmpty() || found.get().getStatus() != PaymentStatus.PENDING) {
            return Optional.empty();
        }
        PaymentAttempt attempt = PaymentAttempt.builder()
                .payment(found.get())
                .method(method)
                .build();
        return Optional.of(paymentAttemptRepository.saveAndFlush(attempt));
    }

    @Transactional
    public Optional<PluginAttemptResponseDTO> payWith(UUID paymentId, String method) {
        // upisem attempt, sa statusom pending, kasnije cu mu menjati status u zavisnosti od toga ako uspe
        Optional<PaymentAttempt> started = startAttempt(paymentId, method);
        if (started.isEmpty()) {
            return Optional.empty();
        }
        PaymentAttempt attempt = started.get();
        Payment payment = attempt.getPayment();

        // nadji plugin i ime prodavca u banci za kliknutu metodu
        MerchantMethod mm = merchantMethodRepository
                .findUsable(payment.getMerchant().getId(), PluginStatus.ACTIVE)
                .stream()
                .filter(m -> m.getMethod().getCode().equals(method))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Method not available"));

        String returnUrl = null;
        if (method.equals("CARD")) {
            returnUrl = checkoutUrl(payment);
        }

        //ako je qr metoda, ne treba return url
        PluginAttemptRequestDTO request = new PluginAttemptRequestDTO(
                attempt.getId().toString(),
                method,
                payment.getAmount(),
                payment.getCurrency(),
                mm.getProviderMerchantId(),
                returnUrl,
                payment.getExpiresAt()
        );

        return Optional.of(pluginClient.sendAttempt(mm.getMethod().getPlugin().getBaseUrl(), request));
    }

    @Transactional
    public Optional<Payment> applyResult(AttemptResultDTO result) {
        UUID attemptId = UUID.fromString(result.attemptId());
        AttemptStatus status = AttemptStatus.valueOf(result.status());

        if (paymentAttemptRepository.finish(attemptId, status) == 0) {
            return Optional.empty();
        }
        if (status != AttemptStatus.SUCCEEDED) {
            return Optional.empty();
        }

        Payment payment = paymentAttemptRepository.findById(attemptId).orElseThrow().getPayment();
        if (!sameAmount(payment, result)) {
            log.error("Amount mismatch for attempt {}: expected {} {}, got {} {}, refund needed", attemptId,
                    payment.getAmount(), payment.getCurrency(), result.amount(), result.currency());
            paymentAttemptRepository.changeStatus(attemptId, AttemptStatus.SUCCEEDED, AttemptStatus.REFUND_REQUIRED);
            return Optional.empty();
        }
        if (paymentRepository.markSucceeded(payment.getId(), result.globalTransactionId()) == 0) {
            log.warn("Second successful attempt {} for payment {}, refund needed", attemptId, payment.getId());
            paymentAttemptRepository.changeStatus(attemptId, AttemptStatus.SUCCEEDED, AttemptStatus.REFUND_REQUIRED);
            return Optional.empty();
        }
        Payment paid = paymentRepository.findWithMerchant(payment.getId()).orElseThrow();
        webhookOutbox.enqueue(paid, WebhookOutbox.PAYMENT_SUCCEEDED);
        return Optional.of(paid);
    }

    private boolean sameAmount(Payment payment, AttemptResultDTO result) {
        if (result.amount() == null) {
            return false;
        }
        if (payment.getAmount().compareTo(result.amount()) != 0) {
            return false;
        }
        if (!payment.getCurrency().equals(result.currency())) {
            return false;
        }
        return true;
    }

    @Transactional
    public boolean expire(UUID paymentId) {
        if (paymentRepository.markExpired(paymentId) == 0) {
            return false;
        }
        Payment expired = paymentRepository.findWithMerchant(paymentId).orElseThrow();
        webhookOutbox.enqueue(expired, WebhookOutbox.PAYMENT_EXPIRED);
        return true;
    }

    private CreatePaymentResponseDTO toResponse(Payment payment) {
        return new CreatePaymentResponseDTO(
                payment.getId().toString(),
                checkoutUrl(payment),
                payment.getExpiresAt()
        );
    }

    private String checkoutUrl(Payment payment) {
        return publicUrl + "/checkout.html?paymentId=" + payment.getId();
    }
}