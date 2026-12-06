package rs.sep.psp.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    @Override
    @Transactional
    public void run(String... args) {
        if (merchantRepository.findByMerchantId(MERCHANT_ID).isPresent()) {
            return;
        }

        Merchant merchant = merchantRepository.save(Merchant.builder()
                .merchantId(MERCHANT_ID)
                .name("Parking servis DOO")
                .apiSecretEnc(encryptionService.encrypt(API_SECRET))
                .webhookUrl("http://localhost:8081/api/psp/webhooks")
                .successUrl("http://localhost:5173/payment/success")
                .failedUrl("http://localhost:5173/payment/failed")
                .errorUrl("http://localhost:5173/payment/error")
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