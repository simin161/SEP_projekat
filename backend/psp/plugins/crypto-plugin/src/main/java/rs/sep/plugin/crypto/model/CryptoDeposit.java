package rs.sep.plugin.crypto.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "crypto_deposit")
public class CryptoDeposit {

    @Id
    @Column(length = 66)
    private String txHash;

    @Column(nullable = false)
    private UUID attemptId;

    @Column(nullable = false, length = 42)
    private String sender;

    @Column(nullable = false, precision = 38, scale = 0)
    private BigInteger wei;

    @Column(nullable = false)
    private long blockNumber;

    @Column(nullable = false)
    private Instant blockTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Setter
    private DepositStatus status;

    @Column(nullable = false)
    private Instant createdAt;
}
