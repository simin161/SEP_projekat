package rs.sep.bank.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.Card;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.PaymentFormStatus;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.model.enums.TransactionStatus;
import rs.sep.bank.model.enums.TransactionType;
import rs.sep.bank.repository.BankAccountRepository;
import rs.sep.bank.repository.BankTransactionRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentProcessingService {

    private final BankAccountRepository bankAccountRepository;
    private final PaymentFormRepository paymentFormRepository;
    private final BankTransactionRepository bankTransactionRepository;
    private final Clock clock;

    public void checkForm(PaymentForm form, PaymentMethod method) {
        if (form.getMethod() != method) {
            throw new PaymentException("Payment method does not match");
        }
        if (form.getStatus() != PaymentFormStatus.NEW) {
            throw new PaymentException("Payment is already completed or expired");
        }
        if (!form.getExpiresAt().isAfter(clock.instant())) {
            throw new PaymentException("Payment has expired");
        }
    }

    @Transactional
    public PaymentResultDTO complete(PaymentForm form, BankAccount account, Card card) {
        String paymentId = form.getPaymentId();
        Instant now = clock.instant();

        boolean reserved = bankAccountRepository.reserve(account.getId(), form.getAmount()) == 1;
        if (!reserved) {
            BankTransaction failed = bankTransactionRepository.save(BankTransaction.builder()
                    .paymentForm(form)
                    .type(TransactionType.RESERVATION)
                    .status(TransactionStatus.FAILED)
                    .account(account)
                    .card(card)
                    .amount(form.getAmount())
                    .currency(form.getCurrency())
                    .failureReason("Insufficient funds")
                    .build());
            return new PaymentResultDTO(paymentId, failed.getId(), "FAILED",
                    form.getAmount(), form.getCurrency(), "Insufficient funds");
        }

        boolean markedUsed = paymentFormRepository.markUsed(paymentId, now) == 1;
        if (!markedUsed) {
            throw new PaymentException("Payment is already completed or expired");
        }

        BankTransaction succeeded = bankTransactionRepository.save(BankTransaction.builder()
                .paymentForm(form)
                .type(TransactionType.RESERVATION)
                .status(TransactionStatus.SUCCEEDED)
                .account(account)
                .card(card)
                .amount(form.getAmount())
                .currency(form.getCurrency())
                .globalTransactionId(UUID.randomUUID().toString())
                .acquirerTimestamp(now)
                .build());

        return new PaymentResultDTO(paymentId, succeeded.getId(), "SUCCEEDED",
                form.getAmount(), form.getCurrency(), "Payment successful");
    }
}