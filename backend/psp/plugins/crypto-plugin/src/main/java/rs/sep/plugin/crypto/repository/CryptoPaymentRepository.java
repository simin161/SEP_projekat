package rs.sep.plugin.crypto.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.crypto.model.CryptoPayment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CryptoPaymentRepository extends JpaRepository<CryptoPayment, UUID> {

    @EntityGraph(attributePaths = "wallet")
    Optional<CryptoPayment> findWithWalletByAttemptId(UUID attemptId);

    List<CryptoPayment> findByCreatedAtAfter(Instant time);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CryptoPayment p WHERE p.attemptId = :attemptId")
    Optional<CryptoPayment> findForUpdate(@Param("attemptId") UUID attemptId);

    @Query("""
            SELECT p.attemptId FROM CryptoPayment p
            WHERE p.status = AWAITING AND p.expiresAt < :time
              AND NOT EXISTS (SELECT 1 FROM CryptoDeposit d WHERE d.attemptId = p.attemptId AND d.status = SEEN)
            """)
    List<UUID> findExpired(@Param("time") Instant time);
}
