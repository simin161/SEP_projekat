package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.psp.model.PaymentAttempt;
import rs.sep.psp.model.enums.AttemptStatus;

import java.util.Optional;
import java.util.UUID;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {
    @Modifying
    @Query("update PaymentAttempt a set a.status = :status where a.id = :id and a.status = rs.sep.psp.model.enums.AttemptStatus.PENDING")
    int finish(@Param("id") UUID id, @Param("status") AttemptStatus status);

    Optional<PaymentAttempt> findFirstByPaymentIdOrderByCreatedAtDesc(UUID paymentId);
}