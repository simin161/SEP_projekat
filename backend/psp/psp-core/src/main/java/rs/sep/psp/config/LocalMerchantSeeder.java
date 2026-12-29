package rs.sep.psp.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.util.EncryptionService;


@Slf4j
@Component
@Profile({"local", "demo"})
public class LocalMerchantSeeder implements CommandLineRunner {

    // Isti ID kao u parking-service (sep.psp-client.merchant-id)
    private static final String MERCHANT_ID = "parking-local";
    // ID istog prodavca u banci (bank_merchant)
    private static final String BANK_MERCHANT_ID = "PARKING-001";

    private final MerchantRepository merchantRepository;
    private final MerchantMethodRepository merchantMethodRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final EncryptionService encryptionService;
    @Value("${sep.parking-api-url}")
    private String parkingApiUrl;

    @Value("${sep.parking-web-url}")
    private String parkingWebUrl;
    private final String apiSecret;
    private final String cryptoXpub;

    public LocalMerchantSeeder(MerchantRepository merchantRepository,
                               MerchantMethodRepository merchantMethodRepository,
                               PaymentMethodRepository paymentMethodRepository,
                               EncryptionService encryptionService,
                               @Value("${sep.seed-merchant.api-secret}") String apiSecret,
                               @Value("${sep.seed-merchant.crypto-xpub:}") String cryptoXpub) {
        if (apiSecret.isBlank()) {
            throw new IllegalStateException("sep.seed-merchant.api-secret is not set");
        }
        this.merchantRepository = merchantRepository;
        this.merchantMethodRepository = merchantMethodRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.encryptionService = encryptionService;
        this.apiSecret = apiSecret;
        this.cryptoXpub = cryptoXpub;
    }

    @Override
    @Transactional
    public void run(String... args) {
        Merchant merchant = merchantRepository.findByMerchantId(MERCHANT_ID)
                .orElseGet(this::createMerchant);
        updateAddresses(merchant);
        activateCrypto(merchant);
    }

    private void updateAddresses(Merchant merchant) {
        merchant.setWebhookUrl(parkingApiUrl + "/api/psp/webhooks");
        merchant.setSuccessUrl(parkingWebUrl + "/payment/success");
        merchant.setFailedUrl(parkingWebUrl + "/payment/failed");
        merchant.setErrorUrl(parkingWebUrl + "/payment/error");
    }

    private Merchant createMerchant() {
        Merchant merchant = merchantRepository.save(Merchant.builder()
                .merchantId(MERCHANT_ID)
                .name("Parking servis DOO")
                .apiSecretEnc(encryptionService.encrypt(apiSecret))
                .webhookUrl(parkingApiUrl + "/api/psp/webhooks")
                .successUrl(parkingWebUrl + "/payment/success")
                .failedUrl(parkingWebUrl + "/payment/failed")
                .errorUrl(parkingWebUrl + "/payment/error")
                .build());

        activate(merchant, method("IPS_QR"), BANK_MERCHANT_ID);
        activate(merchant, method("CARD"), BANK_MERCHANT_ID);

        log.info("Local merchant {} created", MERCHANT_ID);
        return merchant;
    }

    private void activateCrypto(Merchant merchant) {
        if (cryptoXpub.isBlank()) {
            return;
        }
        PaymentMethod crypto = method("CRYPTO");
        if (merchantMethodRepository.existsById(new MerchantMethodId(merchant.getId(), crypto.getId()))) {
            return;
        }
        activate(merchant, crypto, cryptoXpub);
        log.info("CRYPTO enabled for local merchant {}", MERCHANT_ID);
    }

    private PaymentMethod method(String code) {
        return paymentMethodRepository.findByCode(code).orElseThrow();
    }

    private void activate(Merchant merchant, PaymentMethod method, String providerMerchantId) {
        merchantMethodRepository.save(MerchantMethod.builder()
                .id(new MerchantMethodId(merchant.getId(), method.getId()))
                .merchant(merchant)
                .method(method)
                .active(true)
                .providerMerchantId(providerMerchantId)
                .build());
    }
}