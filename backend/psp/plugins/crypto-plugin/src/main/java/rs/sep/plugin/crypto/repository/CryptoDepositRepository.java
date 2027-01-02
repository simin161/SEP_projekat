package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.crypto.model.CryptoDeposit;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;

public interface CryptoDepositRepository extends JpaRepository<CryptoDeposit, String> {

    @Modifying
    @Query(value = """
            INSERT INTO crypto_deposit (tx_hash, attempt_id, sender, wei, block_number, block_time, status, created_at)
            VALUES (:txHash, :attemptId, :sender, :wei, :blockNumber, :blockTime, 'SEEN', :now)
            ON CONFLICT (tx_hash) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("txHash") String txHash, @Param("attemptId") UUID attemptId,
                       @Param("sender") String sender, @Param("wei") BigInteger wei,
                       @Param("blockNumber") long blockNumber, @Param("blockTime") Instant blockTime,
                       @Param("now") Instant now);
}
