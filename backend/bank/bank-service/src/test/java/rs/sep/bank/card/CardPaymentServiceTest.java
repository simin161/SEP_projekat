package rs.sep.bank.card;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.Card;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.CardStatus;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.repository.PaymentFormRepository;
import rs.sep.bank.service.PaymentProcessingService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CardPaymentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final String PAYMENT_ID = "100020";
    private static final String PAN = "4111111111111111";

    private final CardCrypto crypto = new CardCrypto(new CardProperties("http://localhost", "link",
            new CardProperties.Keys(key(1), key(2), key(3)), false));

    private PaymentFormRepository forms;
    private PaymentProcessingService processing;
    private CardRepository cards;
    private CardPaymentService service;

    private PaymentForm form;
    private BankAccount account;
    private Card card;

    private static String key(int value) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) value);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @BeforeEach
    void setUp() {
        forms = mock(PaymentFormRepository.class);
        processing = mock(PaymentProcessingService.class);
        cards = mock(CardRepository.class);
        service = new CardPaymentService(forms, processing, cards, crypto, Clock.fixed(NOW, ZoneOffset.UTC));

        form = PaymentForm.builder().paymentId(PAYMENT_ID).method(PaymentMethod.CARD).amount(new BigDecimal("350.00"))
                .currency("RSD").expiresAt(NOW.plusSeconds(600)).build();
        account = BankAccount.builder().currency("RSD").build();
        card = card(CardStatus.ACTIVE, 12, 2029);
        given(forms.findById(PAYMENT_ID)).willReturn(Optional.of(form));
        given(cards.findByPanHash(any())).willReturn(Optional.empty());
        given(cards.findByPanHash(crypto.panHash(PAN))).willReturn(Optional.of(card));
        given(processing.fail(any(), any(), any(), any())).willAnswer(inv -> new PaymentResultDTO(PAYMENT_ID,
                UUID.randomUUID(), "FAILED", form.getAmount(), form.getCurrency(), inv.getArgument(3)));
        given(processing.complete(any(), any(), any())).willReturn(new PaymentResultDTO(PAYMENT_ID,
                UUID.randomUUID(), "SUCCEEDED", form.getAmount(), form.getCurrency(), "Payment successful"));
    }

    private Card card(CardStatus status, int month, int year) {
        return Card.builder().account(account).panLast4("1111").holderName("MARKO MARKOVIC")
                .expiryMonth((short) month).expiryYear((short) year).serviceCode("101").status(status).build();
    }

    private CardPaymentRequest request(String pan, String name, String expiry, String cvv) {
        CardPaymentRequest request = new CardPaymentRequest();
        request.setPan(pan);
        request.setHolderName(name);
        request.setExpiry(expiry);
        request.setSecurityCode(cvv);
        return request;
    }

    private String rightCvv() {
        return crypto.cvv(PAN, 12, 2029, "101");
    }

    private String wrongCvv() {
        return "%03d".formatted((Integer.parseInt(rightCvv()) + 1) % 1000);
    }

    private PaymentResultDTO pay(String pan, String name, String expiry, String cvv) {
        return service.pay(PAYMENT_ID, request(pan, name, expiry, cvv));
    }

    /** Neuspeh posle provere forme: forma potrosena preko fail(), kupac vidi shown poruku. */
    private void assertRejected(PaymentResultDTO result, Card expectedCard, String reason, String shown) {
        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.message()).isEqualTo(shown);
        if (expectedCard == null) {
            verify(processing).fail(eq(form), isNull(), isNull(), eq(reason));
        } else {
            verify(processing).fail(form, expectedCard.getAccount(), expectedCard, reason);
        }
        verify(processing, never()).complete(any(), any(), any());
    }

    @Test
    void validCardIsCharged() {
        PaymentResultDTO result = pay("4111 1111 1111 1111", "Marko Markovic", "12/29", rightCvv());

        assertThat(result.status()).isEqualTo("SUCCEEDED");
        verify(processing).checkForm(form, PaymentMethod.CARD);
        verify(processing).complete(form, account, card);
        verify(processing, never()).fail(any(), any(), any(), any());
    }

    @Test
    void nameIsComparedWithoutCaseAndExtraSpaces() {
        assertThat(pay(PAN, "  marko   MARKOVIC ", "12/29", rightCvv()).status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void wrongCvvConsumesTheFormWithGenericMessage() {
        PaymentResultDTO result = pay(PAN, "MARKO MARKOVIC", "12/29", wrongCvv());

        assertRejected(result, card, "Security code does not match", CardPaymentService.INVALID_CARD);
    }

    @Test
    void numberFailingLuhnIsRejectedBeforeLookup() {
        PaymentResultDTO result = pay("4111111111111112", "MARKO MARKOVIC", "12/29", rightCvv());

        assertRejected(result, null, "Card number fails the Luhn check", CardPaymentService.INVALID_CARD);
        verify(cards, never()).findByPanHash(any());
    }

    @Test
    void monthOutOfRangeIsRejected() {
        assertRejected(pay(PAN, "MARKO MARKOVIC", "13/29", rightCvv()), null, "Expiry month out of range",
                CardPaymentService.INVALID_CARD);
    }

    @Test
    void expiredCardIsRejected() {
        assertRejected(pay(PAN, "MARKO MARKOVIC", "11/26", rightCvv()), null, "Card expired (entered date)",
                CardPaymentService.EXPIRED_CARD);
    }

    @Test
    void cardIsValidUntilTheEndOfItsExpiryMonth() {
        Card thisMonth = card(CardStatus.ACTIVE, 12, 2026);
        given(cards.findByPanHash(crypto.panHash(PAN))).willReturn(Optional.of(thisMonth));

        PaymentResultDTO result = pay(PAN, "MARKO MARKOVIC", "12/26", crypto.cvv(PAN, 12, 2026, "101"));

        assertThat(result.status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void unknownCardLooksTheSameAsWrongCvv() {
        PaymentResultDTO result = pay("5105105105105100", "MARKO MARKOVIC", "12/29", rightCvv());

        assertRejected(result, null, "Card not found", CardPaymentService.INVALID_CARD);
    }

    @Test
    void blockedCardIsRejected() {
        Card blocked = card(CardStatus.BLOCKED, 12, 2029);
        given(cards.findByPanHash(crypto.panHash(PAN))).willReturn(Optional.of(blocked));

        assertRejected(pay(PAN, "MARKO MARKOVIC", "12/29", rightCvv()), blocked, "Card is not active",
                CardPaymentService.INVALID_CARD);
    }

    @Test
    void otherHolderNameIsRejected() {
        assertRejected(pay(PAN, "PETAR PETROVIC", "12/29", rightCvv()), card, "Holder name does not match",
                CardPaymentService.INVALID_CARD);
    }

    @Test
    void expiryNotMatchingTheCardIsRejected() {
        assertRejected(pay(PAN, "MARKO MARKOVIC", "11/29", rightCvv()), card, "Expiry date does not match",
                CardPaymentService.INVALID_CARD);
    }

    @Test
    void accountInOtherCurrencyIsRejected() {
        account.setCurrency("EUR");

        PaymentResultDTO result = pay(PAN, "MARKO MARKOVIC", "12/29", rightCvv());

        assertRejected(result, card, "Card account currency EUR differs from RSD",
                "Card cannot be used for payments in RSD");
    }

    @Test
    void dinarCardIsRejectedForEuroPayment() {
        form.setCurrency("EUR");

        PaymentResultDTO result = pay(PAN, "MARKO MARKOVIC", "12/29", rightCvv());

        assertRejected(result, card, "Card account currency RSD differs from EUR",
                "Card cannot be used for payments in EUR");
        verify(processing, never()).complete(any(), any(), any());
    }

    @Test
    void euroCardIsChargedForEuroPayment() {
        form.setCurrency("EUR");
        account.setCurrency("EUR");

        assertThat(pay(PAN, "MARKO MARKOVIC", "12/29", rightCvv()).status()).isEqualTo("SUCCEEDED");
        verify(processing).complete(form, account, card);
        verify(processing, never()).fail(any(), any(), any(), any());
    }

    @Test
    void usedOrExpiredFormIsNotConsumedAgain() {
        willThrow(new PaymentException("Payment is already completed or expired"))
                .given(processing).checkForm(form, PaymentMethod.CARD);

        assertThatThrownBy(() -> pay(PAN, "MARKO MARKOVIC", "12/29", rightCvv()))
                .isInstanceOf(PaymentException.class);
        verify(processing, never()).fail(any(), any(), any(), any());
        verify(processing, never()).complete(any(), any(), any());
    }

    @Test
    void unknownFormIsNotFound() {
        assertThatThrownBy(() -> service.pay("999999", request(PAN, "MARKO MARKOVIC", "12/29", rightCvv())))
                .isInstanceOf(PaymentException.class).hasMessage("Payment not found");
    }

    @Test
    void luhnCheck() {
        assertThat(CardPaymentService.luhnValid("4111111111111111")).isTrue();
        assertThat(CardPaymentService.luhnValid("5555555555554444")).isTrue();
        assertThat(CardPaymentService.luhnValid("79927398713")).isTrue();
        assertThat(CardPaymentService.luhnValid("4111111111111121")).isFalse(); // jedna cifra pogresno ukucana
        assertThat(CardPaymentService.luhnValid("4111111111111110")).isFalse();
    }
}
