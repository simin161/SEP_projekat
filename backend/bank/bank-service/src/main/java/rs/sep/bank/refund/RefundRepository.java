package rs.sep.bank.refund;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Upiti za refundaciju, odvojeni od zajednickih repozitorijuma banke.
 * Svi se pozivaju unutar transakcije RefundService.refund().
 */
public interface RefundRepository extends Repository<BankTransaction, UUID> {

    /**
     * Uspesna rezervacija za formu, zakljucana do kraja transakcije: dva istovremena zahteva za
     * refundaciju istog placanja idu jedan za drugim, pa drugi vidi refundaciju prvog.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM BankTransaction t
            WHERE t.paymentForm = :form
              AND t.type = rs.sep.bank.model.enums.TransactionType.RESERVATION
              AND t.status = rs.sep.bank.model.enums.TransactionStatus.SUCCEEDED
            """)
    Optional<BankTransaction> findSucceededReservationForUpdate(@Param("form") PaymentForm form);

    @Query("""
            SELECT t FROM BankTransaction t
            WHERE t.parentTransaction = :reservation
              AND t.type = rs.sep.bank.model.enums.TransactionType.REFUND
              AND t.status = rs.sep.bank.model.enums.TransactionStatus.SUCCEEDED
            """)
    Optional<BankTransaction> findSucceededRefund(@Param("reservation") BankTransaction reservation);

    /**
     * Rezervisan novac se vraca u raspoloziv. Uslov {@code reserved >= amount} cuva od negativnog
     * stanja: 0 promenjenih redova znaci da novca vise nema u rezervaciji.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE BankAccount a
            SET a.available = a.available + :amount,
                a.reserved = a.reserved - :amount,
                a.version = a.version + 1
            WHERE a.id = :accountId
              AND a.reserved >= :amount
            """)
    int release(@Param("accountId") UUID accountId, @Param("amount") BigDecimal amount);
}
