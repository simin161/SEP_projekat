package rs.sep.psp.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import rs.sep.psp.model.enums.MerchantStatus;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "merchant")
public class Merchant extends BaseEntity {

    @Column(nullable = false, unique = true, length = 64)
    private String merchantId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private byte[] apiSecretEnc;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private MerchantStatus status = MerchantStatus.ACTIVE;

    @Column(nullable = false, length = 2048)
    private String webhookUrl;

    @Column(nullable = false, length = 2048)
    private String successUrl;

    @Column(nullable = false, length = 2048)
    private String failedUrl;

    @Column(nullable = false, length = 2048)
    private String errorUrl;

    @Column(nullable = false)
    @Builder.Default
    private int rateLimitPerMin = 600;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
}
