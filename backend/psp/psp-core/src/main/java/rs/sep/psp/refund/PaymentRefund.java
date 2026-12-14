package rs.sep.psp.refund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Refundacija jednog placanja. Upisuje se kroz PaymentRefundRepository (uslovni upisi), entitet sluzi
 * za citanje (builder samo za testove).
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "payment_refund")
public class PaymentRefund {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private UUID paymentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private Instant refundedAt;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public enum Status {
        /** zahtev primljen, plug-in/banka jos nisu potvrdili */
        PENDING,
        /** novac je vracen za sve uspesne pokusaje placanja */
        SUCCEEDED,
        /** plug-in kaze da nema sta da se vrati */
        FAILED
    }
}
