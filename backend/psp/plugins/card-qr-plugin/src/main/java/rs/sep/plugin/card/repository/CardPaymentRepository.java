package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Upisi koji menjaju stanje su uslovni (WHERE status IN ...) i vracaju broj promenjenih redova:
 * 1 = ovaj poziv je promenio stanje, 0 = neko drugi je vec (ponovljen ili paralelan zahtev).
 * Pozivaju se unutar transakcije (TransactionTemplate u AttemptService).
 */
public interface CardPaymentRepository extends JpaRepository<CardPayment, UUID> {

    /** Callback banke nosi MERCHANT_ID + STAN + PSP_TIMESTAMP, ne attemptId. */
    Optional<CardPayment> findByBankMerchantIdAndStanAndPspTimestamp(String bankMerchantId, long stan,
                                                                      Instant pspTimestamp);

    /**
     * Upisi novi pokusaj u stanju INITIATED, ili ne radi nista ako attemptId vec postoji.
     * STAN se uzima iz sekvence u istom INSERT-u. Vraca 1 ako je red upisan, 0 ako je vec postojao.
     */
    @Modifying
    @Query(value = """
            INSERT INTO card_payment (attempt_id, method, stan, psp_timestamp, bank_merchant_id, amount, currency,
                                      return_url, status, created_at, updated_at)
            VALUES (:attemptId, :method, nextval('stan_seq'), :pspTimestamp, :bankMerchantId, :amount, :currency,
                    :returnUrl, 'INITIATED', :now, :now)
            ON CONFLICT (attempt_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("attemptId") UUID attemptId,
                       @Param("method") String method,
                       @Param("pspTimestamp") Instant pspTimestamp,
                       @Param("bankMerchantId") String bankMerchantId,
                       @Param("amount") BigDecimal amount,
                       @Param("currency") String currency,
                       @Param("returnUrl") String returnUrl,
                       @Param("now") Instant now);

    /** Banka je napravila formu: INITIATED/ERROR -> PENDING i podaci forme. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CardPayment p
               SET p.status = rs.sep.plugin.card.model.CardPaymentStatus.PENDING,
                   p.bankPaymentId = :bankPaymentId,
                   p.paymentUrl = :paymentUrl,
                   p.qrPayload = :qrText,
                   p.qrImage = :qrImage,
                   p.expiresAt = :expiresAt,
                   p.updatedAt = :now
             WHERE p.attemptId = :attemptId
               AND p.status IN :from
            """)
    int markPending(@Param("attemptId") UUID attemptId,
                    @Param("bankPaymentId") String bankPaymentId,
                    @Param("paymentUrl") String paymentUrl,
                    @Param("qrText") String qrText,
                    @Param("qrImage") String qrImage,
                    @Param("expiresAt") Instant expiresAt,
                    @Param("from") Collection<CardPaymentStatus> from,
                    @Param("now") Instant now);

    /** Konacan ishod od banke (callback potvrdjen statusom, ili reconciler): nekonacno stanje -> to. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CardPayment p
               SET p.status = :to,
                   p.globalTransactionId = :globalTransactionId,
                   p.acquirerTimestamp = :acquirerTimestamp,
                   p.updatedAt = :now
             WHERE p.attemptId = :attemptId
               AND p.status IN :from
            """)
    int finish(@Param("attemptId") UUID attemptId,
               @Param("from") Collection<CardPaymentStatus> from,
               @Param("to") CardPaymentStatus to,
               @Param("globalTransactionId") String globalTransactionId,
               @Param("acquirerTimestamp") Instant acquirerTimestamp,
               @Param("now") Instant now);

    /**
     * Reconciler: otvoreni pokusaji kojima je vreme za proveru, najstariji prvi, zakljucani do kraja
     * transakcije. SKIP LOCKED: druga instanca plug-ina uzme druge pokusaje.
     *
     * @param olderThan pokusaj mora biti bez promene bar ovoliko (da ne preteknemo callback ili poziv banci u toku)
     */
    @Query(value = """
            SELECT attempt_id FROM card_payment
             WHERE status IN ('INITIATED', 'PENDING', 'ERROR')
               AND updated_at < :olderThan
               AND (next_check_at IS NULL OR next_check_at <= :now)
             ORDER BY updated_at
             LIMIT :limit
               FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockDueForCheck(@Param("olderThan") Instant olderThan,
                               @Param("now") Instant now,
                               @Param("limit") int limit);

    /** Odlozi sledecu proveru; ne dira updated_at (ono znaci "poslednja promena stanja"). */
    @Modifying
    @Query("UPDATE CardPayment p SET p.nextCheckAt = :next WHERE p.attemptId IN :ids")
    int scheduleNextCheck(@Param("ids") Collection<UUID> ids, @Param("next") Instant next);

    /** Prelaz bez podataka forme (FAILED kad banka odbije, ERROR kad ne odgovori). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE CardPayment p
               SET p.status = :to,
                   p.updatedAt = :now
             WHERE p.attemptId = :attemptId
               AND p.status IN :from
            """)
    int transition(@Param("attemptId") UUID attemptId,
                   @Param("from") Collection<CardPaymentStatus> from,
                   @Param("to") CardPaymentStatus to,
                   @Param("now") Instant now);
}
