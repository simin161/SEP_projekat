package rs.sep.bank.form;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.CreatePaymentFormRequestDTO;
import rs.sep.bank.dto.PaymentFormResponseDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.repository.BankMerchantRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PaymentFormService {

    private static final Duration FORM_TTL = Duration.ofMinutes(15);

    private final BankMerchantRepository merchantRepository;
    private final PaymentFormRepository paymentFormRepository;
    private final Clock clock;
    private final Map<PaymentMethod, PaymentFormHandler> handlers;

    public PaymentFormService(BankMerchantRepository merchantRepository,
                              PaymentFormRepository paymentFormRepository,
                              Clock clock,
                              List<PaymentFormHandler> handlerList) {
        this.merchantRepository = merchantRepository;
        this.paymentFormRepository = paymentFormRepository;
        this.clock = clock;
        this.handlers = handlerList.stream()
                .collect(Collectors.toMap(PaymentFormHandler::method, Function.identity()));
    }

    @Transactional
    public PaymentFormResponseDTO create(CreatePaymentFormRequestDTO request) {
        BankMerchant merchant = merchantRepository.findById(request.merchantId())
                .filter(BankMerchant::isActive)
                .orElseThrow(() -> new PaymentException("Unknown or inactive merchant"));

        PaymentFormHandler handler = handlers.get(request.method());
        if (handler == null) {
            throw new PaymentException("Payment method not supported: " + request.method());
        }

        Optional<PaymentForm> existing = paymentFormRepository
                .findByMerchantAndStanAndPspTimestamp(merchant, request.stan(), request.pspTimestamp());
        if (existing.isPresent()) {
            return handler.buildResponse(existing.get());
        }

        PaymentForm form = PaymentForm.builder()
                .paymentId(String.valueOf(paymentFormRepository.nextPaymentId()))
                .merchant(merchant)
                .method(request.method())
                .stan(request.stan())
                .pspTimestamp(request.pspTimestamp())
                .amount(request.amount())
                .currency(request.currency())
                .expiresAt(clock.instant().plus(FORM_TTL))
                .build();

        return handler.buildResponse(paymentFormRepository.save(form));
    }
}