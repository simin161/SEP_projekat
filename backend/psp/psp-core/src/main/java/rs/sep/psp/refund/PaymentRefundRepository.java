package rs.sep.psp.refund;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, UUID> {

    /**
     * Svi uspesni pokusaji placanja. Obicno jedan; dva ako je kupac platio dvaput (npr. QR i kartica),
     * pa se tad vraca oba, jer sesija nije aktivirana nijednim.
     */
    @Query("""
            SELECT new rs.sep.psp.refund.RefundTarget(a.id, m.plugin.baseUrl)
            FROM PaymentAttempt a, PaymentMethod m
            WHERE a.payment.id = :paymentId
              AND a.status = rs.sep.psp.model.enums.AttemptStatus.SUCCEEDED
              AND m.code = a.method
            ORDER BY a.createdAt
            """)
    List<RefundTarget> findSucceededAttempts(@Param("paymentId") UUID paymentId);

    Optional<PaymentRefund> findByPaymentId(UUID paymentId);

    /** Upisi PENDING refundaciju, ili ne radi nista ako za placanje vec postoji. */
    @Modifying
    @Query(value = """
            INSERT INTO payment_refund (id, payment_id, status, created_at, updated_at)
            VALUES (:id, :paymentId, 'PENDING', :now, :now)
            ON CONFLICT (payment_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("paymentId") UUID paymentId, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE payment_refund SET status = 'SUCCEEDED', refunded_at = :now, updated_at = :now "
            + "WHERE id = :id AND status <> 'SUCCEEDED'", nativeQuery = true)
    int markSucceeded(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE payment_refund SET status = 'FAILED', updated_at = :now "
            + "WHERE id = :id AND status = 'PENDING'", nativeQuery = true)
    int markFailed(@Param("id") UUID id, @Param("now") Instant now);
}
