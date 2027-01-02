package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.DepositStatus;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CryptoDepositRepository extends JpaRepository<CryptoDeposit, String> {

    @Modifying
    @Query(value = """
            INSERT INTO crypto_deposit (tx_hash, attempt_id, sender, wei, block_number, block_time, status, created_at)
            VALUES (:txHash, :attemptId, :sender, :wei, :blockNumber, :blockTime, 'SEEN', :now)
            ON CONFLICT (tx_hash) DO UPDATE
            SET status = 'SEEN', block_number = EXCLUDED.block_number, block_time = EXCLUDED.block_time,
                created_at = EXCLUDED.created_at
            WHERE crypto_deposit.status = 'DROPPED'
            """, nativeQuery = true)
    int recordSeen(@Param("txHash") String txHash, @Param("attemptId") UUID attemptId,
                   @Param("sender") String sender, @Param("wei") BigInteger wei,
                   @Param("blockNumber") long blockNumber, @Param("blockTime") Instant blockTime,
                   @Param("now") Instant now);

    List<CryptoDeposit> findByStatusOrderByBlockNumber(DepositStatus status);

    boolean existsByAttemptIdAndStatus(UUID attemptId, DepositStatus status);

    @Query("SELECT d.attemptId FROM CryptoDeposit d WHERE d.txHash = :txHash")
    Optional<UUID> findAttemptId(@Param("txHash") String txHash);

    @Query("""
            SELECT d.txHash FROM CryptoDeposit d
            WHERE d.status = TO_RETURN
              AND NOT EXISTS (SELECT 1 FROM CryptoRefund r WHERE r.depositTxHash = d.txHash)
            ORDER BY d.blockNumber
            """)
    List<String> findNotReturned();
}
