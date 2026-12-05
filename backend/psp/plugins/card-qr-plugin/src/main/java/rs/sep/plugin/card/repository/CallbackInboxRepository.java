package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.card.model.CallbackInbox;

import java.time.Instant;
import java.util.UUID;

public interface CallbackInboxRepository extends JpaRepository<CallbackInbox, Long> {

    /**
     * Zabelezi rezultat banke za pokusaj. 1 = prvi put, 0 = isti (attempt, status) je vec obradjen
     * (ponovljen callback ili callback + reconciler) - tada se dalje nista ne radi.
     */
    @Modifying
    @Query(value = """
            INSERT INTO callback_inbox (attempt_id, status, global_transaction_id, acquirer_timestamp, received_at)
            VALUES (:attemptId, :status, :globalTransactionId, :acquirerTimestamp, :receivedAt)
            ON CONFLICT (attempt_id, status) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("attemptId") UUID attemptId,
                       @Param("status") String status,
                       @Param("globalTransactionId") String globalTransactionId,
                       @Param("acquirerTimestamp") Instant acquirerTimestamp,
                       @Param("receivedAt") Instant receivedAt);
}
