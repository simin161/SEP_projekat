package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.TransactionType;

import java.util.Optional;
import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
    /** Poslednja transakcija zadatog tipa; status placanja gleda samo RESERVATION, ne i kasniji REFUND. */
    Optional<BankTransaction> findFirstByPaymentFormAndTypeOrderByCreatedAtDesc(PaymentForm paymentForm,
                                                                                  TransactionType type);
}