package rs.sep.plugin.crypto.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.Hash;
import org.web3j.crypto.RawTransaction;
import org.web3j.crypto.TransactionEncoder;
import org.web3j.utils.Numeric;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.Fees;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.RefundStatus;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoRefundRepository;

import java.math.BigInteger;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
public class RefundSender {

    private static final Pattern PRIVATE_KEY = Pattern.compile("(0x)?[0-9a-fA-F]{64}");
    private static final BigInteger GAS_LIMIT = BigInteger.valueOf(100_000);

    private final ChainClient chain;
    private final CryptoDepositRepository deposits;
    private final CryptoRefundRepository refunds;
    private final TransactionTemplate tx;
    private final long chainId;
    private final Credentials wallet;

    public RefundSender(ChainClient chain, CryptoDepositRepository deposits, CryptoRefundRepository refunds,
                        CryptoProperties properties, PlatformTransactionManager transactionManager) {
        this.chain = chain;
        this.deposits = deposits;
        this.refunds = refunds;
        this.tx = new TransactionTemplate(transactionManager);
        this.chainId = properties.chainId();
        this.wallet = loadWallet(properties.refundPrivateKey());
    }

    public CryptoRefund send(String depositTxHash, UUID refundId) {
        Optional<CryptoRefund> existing = refunds.findById(depositTxHash);
        if (existing.isPresent()) {
            return existing.get();
        }
        if (wallet == null) {
            throw new RefundException.Unavailable("Refund wallet is not configured");
        }

        long networkNonce = chain.pendingNonce(wallet.getAddress());
        Fees fees = chain.fees();
        Outcome outcome = tx.execute(status -> create(depositTxHash, refundId, networkNonce, fees));
        if (outcome.created()) {
            broadcast(outcome.refund());
        }
        return outcome.refund();
    }

    private record Outcome(CryptoRefund refund, boolean created) {
    }

    private Outcome create(String depositTxHash, UUID refundId, long networkNonce, Fees fees) {
        refunds.lock();
        Optional<CryptoRefund> existing = refunds.findById(depositTxHash);
        if (existing.isPresent()) {
            return new Outcome(existing.get(), false);
        }

        CryptoDeposit deposit = deposits.findById(depositTxHash).orElseThrow();
        long nonce = Math.max(networkNonce,
                refunds.findLastNonce(wallet.getAddress()).map(last -> last + 1).orElse(0L));
        byte[] signed = TransactionEncoder.signMessage(RawTransaction.createEtherTransaction(chainId,
                BigInteger.valueOf(nonce), GAS_LIMIT, deposit.getSender(), deposit.getWei(),
                fees.maxPriorityFee(), fees.maxFee()), wallet);

        CryptoRefund refund = CryptoRefund.builder()
                .depositTxHash(depositTxHash)
                .refundId(refundId)
                .wallet(wallet.getAddress())
                .recipient(deposit.getSender())
                .wei(deposit.getWei())
                .nonce(nonce)
                .signedTx(Numeric.toHexString(signed))
                .refundTxHash(Numeric.toHexString(Hash.sha3(signed)))
                .status(RefundStatus.SENT)
                .build();
        refunds.saveAndFlush(refund);
        return new Outcome(refund, true);
    }

    private void broadcast(CryptoRefund refund) {
        try {
            chain.broadcast(refund.getSignedTx());
            log.info("Refund {} of deposit {} sent", refund.getRefundTxHash(), refund.getDepositTxHash());
        } catch (ChainUnavailableException e) {
            log.warn("Refund {} not sent, will retry: {}", refund.getRefundTxHash(), e.getMessage());
        }
    }

    private static Credentials loadWallet(String privateKey) {
        if (privateKey == null || privateKey.isBlank()) {
            log.warn("Refund wallet is not configured, crypto refunds will wait");
            return null;
        }
        if (!PRIVATE_KEY.matcher(privateKey).matches()) {
            throw new IllegalStateException("sep.crypto.refund-private-key is not valid");
        }
        Credentials credentials = Credentials.create(privateKey);
        log.info("Refund wallet: {}", credentials.getAddress());
        return credentials;
    }
}
