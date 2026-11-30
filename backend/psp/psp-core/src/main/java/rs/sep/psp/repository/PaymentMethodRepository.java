package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.psp.model.PaymentMethod;

import java.util.UUID;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, UUID> {
}
