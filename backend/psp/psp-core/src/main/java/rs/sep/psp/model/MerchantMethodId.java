package rs.sep.psp.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@Embeddable
public class MerchantMethodId implements Serializable {

    @Column(name = "merchant_id")
    private UUID merchantId;

    @Column(name = "method_id")
    private UUID methodId;
}
