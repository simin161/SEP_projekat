package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.PaymentForm;

import java.time.Instant;
import java.util.Optional;

public interface PaymentFormRepository extends JpaRepository<PaymentForm, String> {
    @Modifying
    @Query("""
            UPDATE PaymentForm f
            SET f.status = rs.sep.bank.model.enums.PaymentFormStatus.USED,
                f.usedAt = :now
            WHERE f.paymentId = :paymentId
              AND f.status = rs.sep.bank.model.enums.PaymentFormStatus.NEW
              AND f.expiresAt > :now
            """)
    int markUsed(@Param("paymentId") String paymentId, @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE PaymentForm f
            SET f.status = rs.sep.bank.model.enums.PaymentFormStatus.EXPIRED
            WHERE f.status = rs.sep.bank.model.enums.PaymentFormStatus.NEW
              AND f.expiresAt <= :now
            """)
    int expireOld(@Param("now") Instant now);

    @Query(value = "SELECT nextval('payment_id_seq')", nativeQuery = true)
    long nextPaymentId();

    Optional<PaymentForm> findByMerchantAndStanAndPspTimestamp(BankMerchant merchant, long stan, Instant pspTimestamp);
}