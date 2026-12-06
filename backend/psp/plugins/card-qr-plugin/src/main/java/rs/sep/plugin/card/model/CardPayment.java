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
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Jedan pokusaj placanja karticom ili QR-om, kako ga vidi plug-in. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "card_payment")
public class CardPayment {

    /** ID iz psp_db.payment_attempt. */
    @Id
    private UUID attemptId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod method;

    @Column(nullable = false)
    private long stan;

    @Column(nullable = false)
    private Instant pspTimestamp;

    /** MERCHANT_ID kod banke (merchant_method.provider_merchant_id u PSP-u). */
    @Column(nullable = false)
    private String bankMerchantId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    /** PAYMENT_ID od banke. */
    @Column(length = 23)
    private String bankPaymentId;

    @Column(length = 2048)
    private String paymentUrl;

    @Column(columnDefinition = "text")
    private String qrPayload;

    /** QR kao PNG (Base64) od banke, da ponovljen zahtev vrati isti odgovor. */
    @Column(columnDefinition = "text")
    private String qrImage;

    /** Samo za CARD: kuda banka vraca kupca posle placanja. */
    @Column(length = 2048)
    private String returnUrl;

    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private CardPaymentStatus status = CardPaymentStatus.INITIATED;

    private String globalTransactionId;

    private Instant acquirerTimestamp;

    /** Reconciler: najranije sledece pitanje banci (null = cim pokusaj bude dovoljno star). */
    private Instant nextCheckAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;
}
