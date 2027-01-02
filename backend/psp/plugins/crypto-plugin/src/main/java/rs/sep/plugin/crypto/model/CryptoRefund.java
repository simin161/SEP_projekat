package rs.sep.plugin.crypto.model;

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
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "crypto_refund")
public class CryptoRefund implements Persistable<String> {

    @Id
    @Column(length = 66)
    private String depositTxHash;

    private UUID refundId;

    @Column(nullable = false, length = 42)
    private String wallet;

    @Column(nullable = false, length = 42)
    private String recipient;

    @Column(nullable = false, precision = 38, scale = 0)
    private BigInteger wei;

    @Column(nullable = false)
    private long nonce;

    @Column(nullable = false, columnDefinition = "text")
    private String signedTx;

    @Column(nullable = false, unique = true, length = 66)
    private String refundTxHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RefundStatus status;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant confirmedAt;

    @Override
    public String getId() {
        return depositTxHash;
    }

    @Override
    public boolean isNew() {
        return createdAt == null;
    }
}
