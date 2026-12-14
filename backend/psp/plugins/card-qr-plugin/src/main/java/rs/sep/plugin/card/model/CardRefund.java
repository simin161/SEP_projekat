package rs.sep.plugin.card.model;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Refundacija jednog pokusaja. Upisuje se kroz CardRefundRepository (uslovni upisi), entitet sluzi
 * za citanje (builder samo za testove).
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "card_refund")
public class CardRefund {

    @Id
    private UUID attemptId;

    @Column(nullable = false)
    private UUID refundId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(precision = 14, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    private String globalTransactionId;

    private Instant refundedAt;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public enum Status {
        /** zahtev primljen, banka jos nije potvrdila (ili nije odgovorila) */
        PENDING,
        /** banka je vratila novac */
        SUCCEEDED,
        /** banka kaze da nema sta da se vrati */
        FAILED
    }
}
