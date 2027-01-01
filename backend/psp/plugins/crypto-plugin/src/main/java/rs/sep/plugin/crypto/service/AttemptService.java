package rs.sep.plugin.crypto.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.web3j.crypto.Keys;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.dto.AttemptStatusResponse;
import rs.sep.plugin.crypto.dto.InitiateAttemptRequest;
import rs.sep.plugin.crypto.dto.InitiateAttemptResponse;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.HdWallet;
import rs.sep.plugin.crypto.price.EthAmountService;
import rs.sep.plugin.crypto.price.EthQuote;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;
import rs.sep.plugin.crypto.repository.HdWalletRepository;
import rs.sep.plugin.crypto.wallet.InvalidXpubException;
import rs.sep.plugin.crypto.wallet.PaymentUri;
import rs.sep.plugin.crypto.wallet.XpubAddressDeriver;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class AttemptService {

    private static final String METHOD = "CRYPTO";
    private static final String ASSET = "ETH";
    private static final String SHOW_ADDRESS = "SHOW_ADDRESS";
    private static final int WEI_DECIMALS = 18;
    private static final int SHOWN_DECIMALS = 6;

    private final CryptoPaymentRepository payments;
    private final HdWalletRepository wallets;
    private final XpubAddressDeriver addressDeriver;
    private final EthAmountService ethAmountService;
    private final CryptoProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String network;

    public AttemptService(CryptoPaymentRepository payments, HdWalletRepository wallets,
                          XpubAddressDeriver addressDeriver, EthAmountService ethAmountService,
                          CryptoProperties properties, PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.wallets = wallets;
        this.addressDeriver = addressDeriver;
        this.ethAmountService = ethAmountService;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.network = "eip155:" + properties.chainId();
    }

    public record Outcome(InitiateAttemptResponse response, boolean created) {
    }

    public Outcome initiate(InitiateAttemptRequest request) {
        Optional<CryptoPayment> existing = payments.findWithWalletByAttemptId(request.attemptId());
        if (existing.isPresent()) {
            return repeated(existing.get(), request);
        }

        Instant settleBy = request.expiresAt().truncatedTo(ChronoUnit.MICROS);
        Instant payUntil = settleBy.minus(properties.payMargin());
        if (payUntil.isBefore(clock.instant().plus(properties.minPayTime()))) {
            throw new AttemptException.Rejected("Too little time left to pay");
        }
        requireValidXpub(request.bankMerchantId());

        EthQuote quote = ethAmountService.quote(request.amount(), request.currency());
        try {
            CryptoPayment payment = tx.execute(status -> reserveAddress(request, quote, payUntil, settleBy));
            return new Outcome(toResponse(payment), true);
        } catch (DataIntegrityViolationException e) {
            CryptoPayment stored = payments.findWithWalletByAttemptId(request.attemptId()).orElseThrow(() -> e);
            return repeated(stored, request);
        }
    }

    public Optional<AttemptStatusResponse> find(UUID attemptId) {
        return payments.findById(attemptId).map(AttemptService::toStatus);
    }

    private CryptoPayment reserveAddress(InitiateAttemptRequest request, EthQuote quote, Instant payUntil,
                                         Instant settleBy) {
        String xpub = request.bankMerchantId();
        wallets.insertIfAbsent(UUID.randomUUID(), network, xpub);
        HdWallet wallet = wallets.findForUpdate(network, xpub).orElseThrow();
        int index = wallet.getNextIndex();
        wallet.setNextIndex(index + 1);

        CryptoPayment payment = CryptoPayment.builder()
                .attemptId(request.attemptId())
                .wallet(wallet)
                .derivationIndex(index)
                .address(addressDeriver.address(xpub, index).toLowerCase(Locale.ROOT))
                .asset(ASSET)
                .amount(request.amount())
                .currency(request.currency())
                .ethPrice(quote.ethPrice())
                .expectedWei(quote.wei())
                .expiresAt(payUntil)
                .settleBy(settleBy)
                .build();
        payments.saveAndFlush(payment);
        return payment;
    }

    private void requireValidXpub(String xpub) {
        try {
            addressDeriver.address(xpub, 0);
        } catch (InvalidXpubException e) {
            throw new AttemptException.Rejected("Merchant wallet is not valid");
        }
    }

    private Outcome repeated(CryptoPayment payment, InitiateAttemptRequest request) {
        boolean sameRequest = payment.getAmount().compareTo(request.amount()) == 0
                && payment.getCurrency().equals(request.currency())
                && payment.getWallet().getXpub().equals(request.bankMerchantId());
        if (!sameRequest) {
            throw new AttemptException.Conflict();
        }
        return new Outcome(toResponse(payment), false);
    }

    private InitiateAttemptResponse toResponse(CryptoPayment payment) {
        String address = Keys.toChecksumAddress(payment.getAddress());
        BigInteger wei = payment.getExpectedWei();
        String amount = new BigDecimal(wei, WEI_DECIMALS).setScale(SHOWN_DECIMALS).toPlainString();
        return new InitiateAttemptResponse(payment.getAttemptId(), SHOW_ADDRESS,
                PaymentUri.of(address, properties.chainId(), wei), payment.getExpiresAt(), address, amount,
                payment.getAsset());
    }

    private static AttemptStatusResponse toStatus(CryptoPayment payment) {
        String status = switch (payment.getStatus()) {
            case AWAITING -> "PENDING";
            case CONFIRMED -> "SUCCEEDED";
            case FAILED -> "FAILED";
            case EXPIRED -> "EXPIRED";
        };
        return new AttemptStatusResponse(payment.getAttemptId(), METHOD, status, payment.getAmount(),
                payment.getCurrency(), payment.getTxHash());
    }
}
