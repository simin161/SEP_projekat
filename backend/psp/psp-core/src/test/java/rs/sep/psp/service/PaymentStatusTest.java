package rs.sep.psp.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import rs.sep.psp.dto.response.PaymentStatusResponseDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.enums.PaymentStatus;
import rs.sep.psp.repository.PaymentRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class PaymentStatusTest {

    private static final UUID PAYMENT_ID = UUID.fromString("9a7b6c5d-4e3f-4a1b-8c2d-0e1f2a3b4c5d");
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-16T10:15:00Z");

    @Mock
    PaymentRepository paymentRepository;

    @InjectMocks
    PaymentService service;

    private final Merchant merchant = Merchant.builder().merchantId("parking-local").build();

    @Test
    void statusCarriesEverythingTheMerchantHasToCheck() {
        Payment payment = Payment.builder().merchant(merchant).merchantOrderId("ORDER-7")
                .amount(new BigDecimal("100.00")).currency("RSD").status(PaymentStatus.SUCCEEDED)
                .globalTransactionId("GTX-1").expiresAt(EXPIRES_AT).build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        given(paymentRepository.findByMerchantAndMerchantOrderId(merchant, "ORDER-7")).willReturn(Optional.of(payment));

        assertThat(service.findStatus(merchant, "ORDER-7")).contains(new PaymentStatusResponseDTO(
                PAYMENT_ID.toString(), "ORDER-7", "SUCCEEDED", "100.00", "RSD", "GTX-1", EXPIRES_AT));
    }

    @Test
    void orderWithoutPaymentHasNoStatus() {
        given(paymentRepository.findByMerchantAndMerchantOrderId(merchant, "ORDER-8")).willReturn(Optional.empty());

        assertThat(service.findStatus(merchant, "ORDER-8")).isEmpty();
    }
}
