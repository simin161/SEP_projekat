package rs.sep.psp.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.util.EncryptionService;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class LocalMerchantSeederTest {

    private static final UUID MERCHANT_ID = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000001");
    private static final UUID CRYPTO_ID = UUID.fromString("c0000000-0000-0000-0000-000000000004");
    private static final MerchantMethodId MERCHANT_CRYPTO_ID = new MerchantMethodId(MERCHANT_ID, CRYPTO_ID);
    private static final String XPUB = "xpub-of-the-merchant";

    private final MerchantRepository merchantRepository = mock(MerchantRepository.class);
    private final MerchantMethodRepository merchantMethodRepository = mock(MerchantMethodRepository.class);
    private final PaymentMethodRepository paymentMethodRepository = mock(PaymentMethodRepository.class);

    private final EncryptionService encryptionService = mock(EncryptionService.class);

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withPropertyValues("spring.profiles.active=local", "sep.seed-merchant.api-secret=merchant-secret")
            .withBean(MerchantRepository.class, () -> merchantRepository)
            .withBean(MerchantMethodRepository.class, () -> merchantMethodRepository)
            .withBean(PaymentMethodRepository.class, () -> paymentMethodRepository)
            .withBean(EncryptionService.class, () -> encryptionService)
            .withUserConfiguration(LocalMerchantSeeder.class);

    @BeforeEach
    void merchantAlreadyExists() {
        Merchant merchant = Merchant.builder().merchantId("parking-local").build();
        ReflectionTestUtils.setField(merchant, "id", MERCHANT_ID);
        PaymentMethod crypto = PaymentMethod.builder().code("CRYPTO").build();
        ReflectionTestUtils.setField(crypto, "id", CRYPTO_ID);

        given(merchantRepository.findByMerchantId("parking-local")).willReturn(Optional.of(merchant));
        given(paymentMethodRepository.findByCode("CRYPTO")).willReturn(Optional.of(crypto));
    }

    @Test
    void seederAddsCryptoToExistingMerchant() {
        given(merchantMethodRepository.existsById(MERCHANT_CRYPTO_ID)).willReturn(false, true);

        context.withPropertyValues("sep.seed-merchant.crypto-xpub=" + XPUB).run(started -> {
            LocalMerchantSeeder seeder = started.getBean(LocalMerchantSeeder.class);
            seeder.run();
            seeder.run();
        });

        ArgumentCaptor<MerchantMethod> saved = ArgumentCaptor.forClass(MerchantMethod.class);
        verify(merchantMethodRepository, times(1)).save(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(MERCHANT_CRYPTO_ID);
        assertThat(saved.getValue().getProviderMerchantId()).isEqualTo(XPUB);
        assertThat(saved.getValue().isActive()).isTrue();
        verify(merchantRepository, never()).save(any());
    }

    @Test
    void seederSkipsCryptoWithoutXpub() {
        context.withPropertyValues("sep.seed-merchant.crypto-xpub=")
                .run(started -> started.getBean(LocalMerchantSeeder.class).run());

        verify(merchantMethodRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "demo"})
    void createsMerchantWithConfiguredSecret(String profile) {
        given(merchantRepository.findByMerchantId("parking-local")).willReturn(Optional.empty());
        given(merchantRepository.save(any())).willAnswer(invocation -> {
            Merchant merchant = invocation.getArgument(0);
            ReflectionTestUtils.setField(merchant, "id", MERCHANT_ID);
            return merchant;
        });
        given(paymentMethodRepository.findByCode(any())).willReturn(Optional.of(new PaymentMethod()));

        context.withPropertyValues("spring.profiles.active=" + profile)
                .run(started -> started.getBean(LocalMerchantSeeder.class).run());

        verify(encryptionService).encrypt("merchant-secret");
        verify(merchantRepository).save(any());
    }

    @Test
    void merchantIsNotSeededWithoutProfile() {
        context.withPropertyValues("spring.profiles.active=")
                .run(started -> assertThat(started).doesNotHaveBean(LocalMerchantSeeder.class));
    }

    @Test
    void blankSecretStopsStartup() {
        context.withPropertyValues("spring.profiles.active=demo", "sep.seed-merchant.api-secret=")
                .run(started -> assertThat(started).hasFailed());
    }
}
