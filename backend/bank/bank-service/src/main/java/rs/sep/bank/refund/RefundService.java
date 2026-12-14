package rs.sep.bank.refund;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.TransactionStatus;
import rs.sep.bank.model.enums.TransactionType;
import rs.sep.bank.repository.BankMerchantRepository;
import rs.sep.bank.repository.BankTransactionRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Refundacija placanja (spec: kupac je platio, a sesija se nije aktivirala ili produzila).
 *
 * <p>Banka novac samo rezervise (available -> reserved) i nikad ga ne prebacuje prodavcu, pa je
 * povracaj obrnut korak: reserved -> available na racunu kupca. Sve u jednoj transakciji:
 * <ol>
 *   <li>zakljuca uspesnu rezervaciju placanja (red u bank_transaction);</li>
 *   <li>ako refundacija vec postoji, vrati nju (ponovljen zahtev);</li>
 *   <li>vrati novac na racun i upise REFUND transakciju vezanu za rezervaciju (parent_tx_id).</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    private final BankMerchantRepository merchantRepository;
    private final PaymentFormRepository paymentFormRepository;
    private final RefundRepository refundRepository;
    private final BankTransactionRepository transactionRepository;
    private final Clock clock;

    @Transactional
    public RefundResponse refund(RefundRequest request) {
        BankMerchant merchant = merchantRepository.findById(request.merchantId())
                .orElseThrow(() -> new RefundException.NotFound("Payment not found"));
        PaymentForm form = paymentFormRepository
                .findByMerchantAndStanAndPspTimestamp(merchant, request.stan(), request.pspTimestamp())
                .orElseThrow(() -> new RefundException.NotFound("Payment not found"));

        BankTransaction reservation = refundRepository.findSucceededReservationForUpdate(form)
                .orElseThrow(() -> new RefundException.NotRefundable("Payment has no successful charge"));

        Optional<BankTransaction> existing = refundRepository.findSucceededRefund(reservation);
        if (existing.isPresent()) {
            log.info("Payment {} already refunded, returning the existing refund", form.getPaymentId());
            return toResponse(form, reservation, existing.get());
        }

        if (refundRepository.release(reservation.getAccount().getId(), reservation.getAmount()) != 1) {
            // Ne bi smelo da se desi: rezervisan novac nikad ne izlazi drugim putem.
            throw new IllegalStateException("Account of payment " + form.getPaymentId()
                    + " has less reserved money than the payment");
        }

        Instant now = clock.instant();
        BankTransaction refund = transactionRepository.save(BankTransaction.builder()
                .paymentForm(form)
                .type(TransactionType.REFUND)
                .status(TransactionStatus.SUCCEEDED)
                .account(reservation.getAccount())
                .card(reservation.getCard())
                .parentTransaction(reservation)
                .amount(reservation.getAmount())
                .currency(reservation.getCurrency())
                .globalTransactionId(UUID.randomUUID().toString())
                .acquirerTimestamp(now)
                .build());
        log.info("Payment {} refunded: {} {}", form.getPaymentId(), refund.getAmount(), refund.getCurrency());
        return toResponse(form, reservation, refund);
    }

    private static RefundResponse toResponse(PaymentForm form, BankTransaction reservation, BankTransaction refund) {
        return new RefundResponse(form.getPaymentId(), refund.getStatus().name(), refund.getAmount(),
                refund.getCurrency(), refund.getGlobalTransactionId(), reservation.getGlobalTransactionId(),
                refund.getAcquirerTimestamp());
    }
}
