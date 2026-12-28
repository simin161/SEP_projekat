package rs.sep.psp.config;

import lombok.RequiredArgsConstructor;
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

import java.util.Optional;

@Slf4j
@Component
@Profile("local")
@RequiredArgsConstructor
public class LocalMerchantSeeder implements CommandLineRunner {

    // Isti ID i kljuc kao u parking-service/application-local.yml
    private static final String MERCHANT_ID = "parking-local";
    private static final String API_SECRET = "local-dev-only-psp-api-secret-0123456789";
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

    @Override
    @Transactional
    public void run(String... args) {
        Optional<Merchant> existing = merchantRepository.findByMerchantId(MERCHANT_ID);
        if (existing.isPresent()) {
            Merchant parking = existing.get();
            parking.setWebhookUrl(parkingApiUrl + "/api/psp/webhooks");
            parking.setSuccessUrl(parkingWebUrl + "/payment/success");
            parking.setFailedUrl(parkingWebUrl + "/payment/failed");
            parking.setErrorUrl(parkingWebUrl + "/payment/error");
            return;
        }

        Merchant merchant = merchantRepository.save(Merchant.builder()
                .merchantId(MERCHANT_ID)
                .name("Parking servis DOO")
                .apiSecretEnc(encryptionService.encrypt(API_SECRET))
                .webhookUrl(parkingApiUrl + "/api/psp/webhooks")
                .successUrl(parkingWebUrl + "/payment/success")
                .failedUrl(parkingWebUrl + "/payment/failed")
                .errorUrl(parkingWebUrl + "/payment/error")
                .build());

        activate(merchant, "IPS_QR");
        activate(merchant, "CARD");

        log.info("Local merchant {} created", MERCHANT_ID);
    }

    private void activate(Merchant merchant, String methodCode) {
        PaymentMethod method = paymentMethodRepository.findByCode(methodCode).orElseThrow();
        merchantMethodRepository.save(MerchantMethod.builder()
                .id(new MerchantMethodId(merchant.getId(), method.getId()))
                .merchant(merchant)
                .method(method)
                .active(true)
                .providerMerchantId(BANK_MERCHANT_ID)
                .build());
    }
}