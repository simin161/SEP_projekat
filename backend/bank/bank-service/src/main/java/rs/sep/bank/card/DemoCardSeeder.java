package rs.sep.bank.card;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.Card;
import rs.sep.bank.model.enums.CardStatus;
import rs.sep.bank.repository.BankAccountRepository;

import java.util.List;
import java.util.UUID;

/**
 * Ubacuje demo kartice (sep.card.demo-cards=true, samo lokalno). Kartice se ne mogu ubaciti SQL-om,
 * jer pan_enc i pan_hash zavise od kljuceva. Ponovno pokretanje ne pravi duplikate.
 * PAN-ovi su javni test brojevi (prolaze Lunovu formulu), ne prave kartice.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sep.card", name = "demo-cards", havingValue = "true")
@RequiredArgsConstructor
public class DemoCardSeeder implements ApplicationRunner {

    private static final UUID MARKO_ACCOUNT = UUID.fromString("b0000000-0000-0000-0000-000000000002");
    private static final UUID PETAR_ACCOUNT = UUID.fromString("b0000000-0000-0000-0000-000000000003");
    private static final UUID MARKO_EUR_ACCOUNT = UUID.fromString("b0000000-0000-0000-0000-000000000004");
    private static final String SERVICE_CODE = "101";
    private static final List<String> DEMO_FORMS = List.of("2001", "2002", "2003");

    private final CardRepository cardRepository;
    private final BankAccountRepository accountRepository;
    private final CardCrypto cardCrypto;
    private final CardFormHandler cardFormHandler;
    private final TransactionTemplate transactionTemplate;

    private record DemoCard(UUID accountId, String pan, String holderName, int month, int year, CardStatus status) {
    }

    private static final List<DemoCard> CARDS = List.of(
            new DemoCard(MARKO_ACCOUNT, "4111111111111111", "MARKO MARKOVIC", 12, 2029, CardStatus.ACTIVE),
            new DemoCard(PETAR_ACCOUNT, "5555555555554444", "PETAR PETROVIC", 6, 2028, CardStatus.ACTIVE),
            new DemoCard(MARKO_ACCOUNT, "4012888888881881", "MARKO MARKOVIC", 1, 2025, CardStatus.ACTIVE),
            new DemoCard(MARKO_ACCOUNT, "5105105105105100", "MARKO MARKOVIC", 12, 2029, CardStatus.BLOCKED),
            new DemoCard(MARKO_EUR_ACCOUNT, "2223003122003222", "MARKO MARKOVIC", 10, 2030, CardStatus.ACTIVE));

    @Override
    public void run(ApplicationArguments args) {
        // Lokalni demo: linkovi sa tokenom za demo forme iz V10, da bi stranica mogla da se proba bez PSP-a.
        DEMO_FORMS.forEach(id -> log.info("Demo card payment link {}: {}", id, cardFormHandler.paymentUrl(id)));
        transactionTemplate.executeWithoutResult(status -> CARDS.forEach(this::insertIfMissing));
        // Lokalni demo: javni test brojevi i CVV koji banka racuna za njih (pravi podaci se nikad ne loguju).
        for (DemoCard card : CARDS) {
            log.info("Demo card {} {} exp {}/{} cvv {} status {}", card.pan(), card.holderName(),
                    "%02d".formatted(card.month()), card.year() % 100,
                    cardCrypto.cvv(card.pan(), card.month(), card.year(), SERVICE_CODE), card.status());
        }
    }

    private void insertIfMissing(DemoCard demo) {
        byte[] panHash = cardCrypto.panHash(demo.pan());
        if (cardRepository.existsByPanHash(panHash)) {
            return;
        }
        BankAccount account = accountRepository.getReferenceById(demo.accountId());
        cardRepository.save(Card.builder()
                .account(account)
                .panHash(panHash)
                .panEnc(cardCrypto.encryptPan(demo.pan()))
                .panLast4(demo.pan().substring(demo.pan().length() - 4))
                .holderName(demo.holderName())
                .expiryMonth((short) demo.month())
                .expiryYear((short) demo.year())
                .serviceCode(SERVICE_CODE)
                .status(demo.status())
                .build());
    }
}
