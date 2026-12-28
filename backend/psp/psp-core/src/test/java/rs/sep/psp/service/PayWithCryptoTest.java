package rs.sep.psp.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import rs.sep.psp.client.PluginClient;
import rs.sep.psp.dto.request.PluginAttemptRequestDTO;
import rs.sep.psp.dto.response.PluginAttemptResponseDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.PaymentAttempt;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.PaymentAttemptRepository;
import rs.sep.psp.repository.PaymentRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PayWithCryptoTest {

    private static final UUID MERCHANT_ID = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000001");
    private static final UUID PAYMENT_ID = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000002");
    private static final UUID ATTEMPT_ID = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000003");
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-26T12:15:00Z");
    private static final String PLUGIN_URL = "http://crypto-plugin:8085";
    private static final String XPUB = "xpub-of-the-merchant";

    @Mock
    PaymentRepository paymentRepository;
    @Mock
    MerchantMethodRepository merchantMethodRepository;
    @Mock
    PaymentAttemptRepository paymentAttemptRepository;
    @Mock
    PluginClient pluginClient;

    @InjectMocks
    PaymentService service;

    @Test
    void pluginGetsPaymentExpiry() {
        Merchant merchant = Merchant.builder().merchantId("parking-local").build();
        ReflectionTestUtils.setField(merchant, "id", MERCHANT_ID);
        Payment payment = Payment.builder().merchant(merchant).amount(new BigDecimal("100.00")).currency("RSD")
                .expiresAt(EXPIRES_AT).build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        PaymentMethod crypto = PaymentMethod.builder().code("CRYPTO")
                .plugin(Plugin.builder().code("crypto").baseUrl(PLUGIN_URL).build()).build();
        MerchantMethod merchantMethod = MerchantMethod.builder().merchant(merchant).method(crypto).active(true)
                .providerMerchantId(XPUB).build();
        PluginAttemptResponseDTO pluginResponse = new PluginAttemptResponseDTO(ATTEMPT_ID.toString(), "SHOW_ADDRESS",
                null, "ethereum:0xabc@11155111?value=670000000000000", null, EXPIRES_AT,
                "0xabc", "0.000670", "ETH");

        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(payment));
        given(paymentAttemptRepository.saveAndFlush(any(PaymentAttempt.class))).willAnswer(invocation -> {
            PaymentAttempt attempt = invocation.getArgument(0);
            ReflectionTestUtils.setField(attempt, "id", ATTEMPT_ID);
            return attempt;
        });
        given(merchantMethodRepository.findUsable(MERCHANT_ID, PluginStatus.ACTIVE))
                .willReturn(List.of(merchantMethod));
        given(pluginClient.sendAttempt(eq(PLUGIN_URL), any())).willReturn(pluginResponse);

        assertThat(service.payWith(PAYMENT_ID, "CRYPTO")).contains(pluginResponse);

        ArgumentCaptor<PluginAttemptRequestDTO> sent = ArgumentCaptor.forClass(PluginAttemptRequestDTO.class);
        verify(pluginClient).sendAttempt(eq(PLUGIN_URL), sent.capture());
        assertThat(sent.getValue()).isEqualTo(new PluginAttemptRequestDTO(ATTEMPT_ID.toString(), "CRYPTO",
                new BigDecimal("100.00"), "RSD", XPUB, null, EXPIRES_AT));
    }
}
