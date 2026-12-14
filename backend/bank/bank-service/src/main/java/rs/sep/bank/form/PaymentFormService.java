package rs.sep.bank.form;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.card.CardFormHandler;
import rs.sep.bank.dto.CreatePaymentFormRequestDTO;
import rs.sep.bank.dto.PaymentCallbackDTO;
import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.dto.PaymentStatusRequestDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.fx.ExchangeRateClient;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.model.enums.TransactionType;
import rs.sep.bank.repository.BankMerchantRepository;
import rs.sep.bank.repository.BankTransactionRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PaymentFormService {

    private static final Duration FORM_TTL = Duration.ofMinutes(15);

    private final BankMerchantRepository merchantRepository;
    private final PaymentFormRepository paymentFormRepository;
    private final BankTransactionRepository bankTransactionRepository;
    private final Clock clock;
    private final QrFormHandler qrFormHandler;
    private final CardFormHandler cardFormHandler;
    private final ExchangeRateClient exchangeRateClient;

    @Transactional
    public PaymentFormResponseDTO create(CreatePaymentFormRequestDTO request) {
        BankMerchant merchant = merchantRepository.findById(request.merchantId())
                .filter(BankMerchant::isActive)
                .orElseThrow(() -> new PaymentException("Unknown or inactive merchant"));

        Optional<PaymentForm> existing = paymentFormRepository
                .findByMerchantAndStanAndPspTimestamp(merchant, request.stan(), request.pspTimestamp());
        if (existing.isPresent()) {
            return buildResponse(existing.get());
        }

        BigDecimal amount = request.amount();
        String currency = request.currency();
        BigDecimal originalAmount = null;
        String originalCurrency = null;
        BigDecimal fxRate = null;

        if (request.method() == PaymentMethod.IPS_QR && !"RSD".equalsIgnoreCase(request.currency())) {
            fxRate = exchangeRateClient.rateToRsd(request.currency());
            originalAmount = request.amount();
            originalCurrency = request.currency();
            amount = request.amount().multiply(fxRate).setScale(2, RoundingMode.HALF_UP);
            currency = "RSD";
        }

        PaymentForm form = PaymentForm.builder()
                .paymentId(String.valueOf(paymentFormRepository.nextPaymentId()))
                .merchant(merchant)
                .method(request.method())
                .stan(request.stan())
                .pspTimestamp(request.pspTimestamp())
                .amount(amount)
                .currency(currency)
                .originalAmount(originalAmount)
                .originalCurrency(originalCurrency)
                .fxRate(fxRate)
                .expiresAt(clock.instant().plus(FORM_TTL))
                .returnUrl(request.returnUrl())
                .build();

        return buildResponse(paymentFormRepository.save(form));
    }

    @Transactional(readOnly = true)
    public Optional<PaymentCallbackDTO> status(PaymentStatusRequestDTO request) {
        Optional<BankMerchant> merchant = merchantRepository.findById(request.merchantId());
        if (merchant.isEmpty()) {
            return Optional.empty();
        }

        Optional<PaymentForm> form = paymentFormRepository
                .findByMerchantAndStanAndPspTimestamp(merchant.get(), request.stan(), request.pspTimestamp());
        if (form.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(toStatus(form.get()));
    }

    private PaymentCallbackDTO toStatus(PaymentForm form) {
        Optional<BankTransaction> transaction =
                bankTransactionRepository.findFirstByPaymentFormAndTypeOrderByCreatedAtDesc(form, TransactionType.RESERVATION);

        String status;
        String globalTransactionId = null;
        Instant acquirerTimestamp = null;

        if (transaction.isPresent()) {
            status = transaction.get().getStatus().name();
            globalTransactionId = transaction.get().getGlobalTransactionId();
            acquirerTimestamp = transaction.get().getAcquirerTimestamp();
        } else if (form.getExpiresAt().isAfter(clock.instant())) {
            status = "PENDING";
        } else {
            status = "EXPIRED";
        }

        return new PaymentCallbackDTO(
                form.getPaymentId(),
                form.getMerchant().getMerchantId(),
                form.getStan(),
                form.getPspTimestamp(),
                status,
                globalTransactionId,
                acquirerTimestamp
        );
    }

    private PaymentFormResponseDTO buildResponse(PaymentForm form) {
        if (form.getMethod() == PaymentMethod.IPS_QR) {
            return qrFormHandler.buildResponse(form);
        }
        if (form.getMethod() == PaymentMethod.CARD) {
            return cardFormHandler.buildResponse(form);
        }
        throw new PaymentException("Payment method not supported: " + form.getMethod());
    }
}