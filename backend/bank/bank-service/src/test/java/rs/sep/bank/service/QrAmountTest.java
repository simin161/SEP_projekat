package rs.sep.bank.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.repository.PaymentFormRepository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class QrAmountTest {

    private static final String ACCOUNT = "845000000040484987";

    @Mock
    PaymentFormRepository paymentFormRepository;

    @Mock
    PaymentProcessingService paymentProcessingService;

    @InjectMocks
    QrPaymentService service;

    // pre svakog testa: u mockovanoj bazi je forma 100001 od 200 RSD
    @BeforeEach
    void setUp() {
        BankAccount account = BankAccount.builder().accountNumber(ACCOUNT).currency("RSD").build();
        BankMerchant merchant = BankMerchant.builder().name("Parking").account(account).build();
        PaymentForm form = PaymentForm.builder().paymentId("100001").merchant(merchant)
                .amount(new BigDecimal("200.00")).currency("RSD").build();

        given(paymentFormRepository.findById("100001")).willReturn(Optional.of(form));
    }

    // pravi QR tekst sa iznosom koji mu damo
    private String qr(String amount) {
        return "K:PR|V:01|C:1|R:" + ACCOUNT + "|N:Parking|I:RSD" + amount + ",00|SF:221|RO:00100001";
    }

    @Test
    void checkAcceptsRealQr() {
        assertThat(service.check(qr("200")).amount()).isEqualByComparingTo("200");
    }

    @Test
    void checkRejectsQrWithChangedAmount() {
        assertThatThrownBy(() -> service.check(qr("20")))
                .isInstanceOf(PaymentException.class)
                .hasMessage("QR amount does not match the payment");
    }

    @Test
    void payRejectsQrWithChangedAmountAndTakesNoMoney() {
        assertThatThrownBy(() -> service.pay(qr("20"), UUID.randomUUID()))
                .isInstanceOf(PaymentException.class)
                .hasMessage("QR amount does not match the payment");

        verify(paymentProcessingService, never()).complete(any(), any(), any());
    }
}