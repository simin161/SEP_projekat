package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.PaymentForm;

public interface PaymentFormRepository extends JpaRepository<PaymentForm, String> {
}