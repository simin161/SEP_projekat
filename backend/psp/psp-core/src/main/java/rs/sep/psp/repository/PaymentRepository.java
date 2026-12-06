package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;

import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByMerchantAndMerchantOrderId(Merchant merchant, String merchantOrderId);
}