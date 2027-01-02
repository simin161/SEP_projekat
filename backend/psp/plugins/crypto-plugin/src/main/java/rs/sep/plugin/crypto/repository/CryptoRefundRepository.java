package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.RefundStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CryptoRefundRepository extends JpaRepository<CryptoRefund, String> {

    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtext('crypto_refund')) AS text)", nativeQuery = true)
    String lock();

    @Query("SELECT MAX(r.nonce) FROM CryptoRefund r WHERE r.wallet = :wallet")
    Optional<Long> findLastNonce(@Param("wallet") String wallet);

    List<CryptoRefund> findByStatusOrderByNonce(RefundStatus status);

    @Transactional
    @Modifying
    @Query("""
            UPDATE CryptoRefund r SET r.status = :status, r.confirmedAt = :now
            WHERE r.depositTxHash = :depositTxHash AND r.status = SENT
            """)
    int finish(@Param("depositTxHash") String depositTxHash, @Param("status") RefundStatus status,
               @Param("now") Instant now);
}
