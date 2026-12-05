package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;

import java.util.Optional;
import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
    Optional<BankTransaction> findFirstByPaymentFormOrderByCreatedAtDesc(PaymentForm paymentForm);
}