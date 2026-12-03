package rs.sep.plugin.card.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** Primljen callback banke; UNIQUE(attempt_id, status) cini ponovljen callback bezopasnim. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "callback_inbox", uniqueConstraints = @UniqueConstraint(columnNames = {"attempt_id", "status"}))
public class CallbackInbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false)
    private UUID attemptId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CardPaymentStatus status;

    private String globalTransactionId;

    private Instant acquirerTimestamp;

    @Column(nullable = false)
    private Instant receivedAt;
}
