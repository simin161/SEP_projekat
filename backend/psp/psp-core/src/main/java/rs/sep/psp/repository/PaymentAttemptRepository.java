package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.PaymentAttempt;
import rs.sep.psp.model.enums.AttemptStatus;
import rs.sep.psp.refund.RefundTarget;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {
    @Modifying
    @Query("update PaymentAttempt a set a.status = :status where a.id = :id and a.status = rs.sep.psp.model.enums.AttemptStatus.PENDING")
    int finish(@Param("id") UUID id, @Param("status") AttemptStatus status);

    Optional<PaymentAttempt> findFirstByPaymentIdOrderByCreatedAtDesc(UUID paymentId);

    @Transactional
    @Modifying
    @Query("update PaymentAttempt a set a.status = :to where a.id = :id and a.status = :from")
    int changeStatus(@Param("id") UUID id, @Param("from") AttemptStatus from, @Param("to") AttemptStatus to);

    //spisak svih placanja kojima treba da se vrati novac i adresu plugina koji treba da vrati novac
    @Query("""
        select new rs.sep.psp.refund.RefundTarget(a.id, m.plugin.baseUrl)
        from PaymentAttempt a, PaymentMethod m
        where a.status = rs.sep.psp.model.enums.AttemptStatus.REFUND_REQUIRED
          and m.code = a.method
        """)
    List<RefundTarget> findRefundRequired();
}