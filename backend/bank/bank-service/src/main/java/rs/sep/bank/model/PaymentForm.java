package rs.sep.bank.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rs.sep.bank.model.enums.PaymentFormStatus;
import rs.sep.bank.model.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "payment_form",
        uniqueConstraints = @UniqueConstraint(columnNames = {"merchant_id", "stan", "psp_timestamp"}))
public class PaymentForm {

    @Id
    @Column(length = 23)
    private String paymentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "merchant_id", nullable = false)
    private BankMerchant merchant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod method;

    @Column(nullable = false)
    private long stan;

    @Column(nullable = false)
    private Instant pspTimestamp;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private PaymentFormStatus status = PaymentFormStatus.NEW;

    private String paymentTokenHash;

    @Column(columnDefinition = "text")
    private String qrPayload;

    @Column(length = 2048)
    private String returnUrl;

    @Column(precision = 14, scale = 2)
    private BigDecimal originalAmount;

    @Column(length = 3)
    private String originalCurrency;

    @Column(precision = 14, scale = 6)
    private BigDecimal fxRate;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
}