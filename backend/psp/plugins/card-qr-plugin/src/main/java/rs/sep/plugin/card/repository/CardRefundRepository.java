package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.card.model.CardRefund;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface CardRefundRepository extends JpaRepository<CardRefund, UUID> {

    /** Upisi PENDING refundaciju, ili ne radi nista ako za pokusaj vec postoji. 1 = upisano, 0 = postojala. */
    @Modifying
    @Query(value = """
            INSERT INTO card_refund (attempt_id, refund_id, status, created_at, updated_at)
            VALUES (:attemptId, :refundId, 'PENDING', :now, :now)
            ON CONFLICT (attempt_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("attemptId") UUID attemptId, @Param("refundId") UUID refundId,
                       @Param("now") Instant now);

    /** Banka je potvrdila povracaj. Iz PENDING (i FAILED, ako je banka kasnije ipak vratila). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE card_refund
               SET status = 'SUCCEEDED', amount = :amount, currency = :currency,
                   global_transaction_id = :globalTransactionId, refunded_at = :refundedAt, updated_at = :now
             WHERE attempt_id = :attemptId AND status <> 'SUCCEEDED'
            """, nativeQuery = true)
    int markSucceeded(@Param("attemptId") UUID attemptId, @Param("amount") BigDecimal amount,
                      @Param("currency") String currency, @Param("globalTransactionId") String globalTransactionId,
                      @Param("refundedAt") Instant refundedAt, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE card_refund SET status = 'FAILED', updated_at = :now "
            + "WHERE attempt_id = :attemptId AND status = 'PENDING'", nativeQuery = true)
    int markFailed(@Param("attemptId") UUID attemptId, @Param("now") Instant now);
}
