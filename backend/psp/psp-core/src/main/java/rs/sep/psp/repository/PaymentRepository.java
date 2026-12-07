package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByMerchantAndMerchantOrderId(Merchant merchant, String merchantOrderId);

    @Modifying(clearAutomatically = true)
    @Query("update Payment p set p.status = rs.sep.psp.model.enums.PaymentStatus.SUCCEEDED, p.globalTransactionId = :gtid where p.id = :id and p.status = rs.sep.psp.model.enums.PaymentStatus.PENDING")
    int markSucceeded(@Param("id") UUID id, @Param("gtid") String globalTransactionId);

    @Query("select p from Payment p join fetch p.merchant where p.id = :id")
    Optional<Payment> findWithMerchant(@Param("id") UUID id);

    @Query("select p from Payment p join fetch p.merchant where p.status = rs.sep.psp.model.enums.PaymentStatus.PENDING and p.expiresAt < :now")
    List<Payment> findExpired(@Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("update Payment p set p.status = rs.sep.psp.model.enums.PaymentStatus.EXPIRED where p.id = :id and p.status = rs.sep.psp.model.enums.PaymentStatus.PENDING")
    int markExpired(@Param("id") UUID id);
}