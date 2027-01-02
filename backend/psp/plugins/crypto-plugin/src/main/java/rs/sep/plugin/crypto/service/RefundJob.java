package rs.sep.plugin.crypto.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.TxReceipt;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.RefundStatus;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoRefundRepository;

import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefundJob {

    private final ChainClient chain;
    private final CryptoDepositRepository deposits;
    private final CryptoRefundRepository refunds;
    private final RefundSender sender;
    private final CryptoProperties properties;
    private final Clock clock;

    @Scheduled(fixedDelay = 15, timeUnit = TimeUnit.SECONDS)
    public void run() {
        checkSentRefunds();
        returnDeposits();
    }

    private void checkSentRefunds() {
        for (CryptoRefund refund : refunds.findByStatusOrderByNonce(RefundStatus.SENT)) {
            try {
                check(refund);
            } catch (ChainUnavailableException e) {
                log.warn("Refund {} not checked, will retry: {}", refund.getRefundTxHash(), e.getMessage());
            } catch (RuntimeException e) {
                log.error("Refund {} could not be checked", refund.getRefundTxHash(), e);
            }
        }
    }

    private void check(CryptoRefund refund) {
        Optional<TxReceipt> receipt = chain.receipt(refund.getRefundTxHash());
        if (receipt.isEmpty()) {
            chain.broadcast(refund.getSignedTx());
            return;
        }
        long confirmations = chain.head() - receipt.get().blockNumber() + 1;
        if (confirmations < properties.requiredConfirmations()) {
            return;
        }
        if (receipt.get().succeeded()) {
            refunds.finish(refund.getDepositTxHash(), RefundStatus.CONFIRMED, clock.instant());
            log.info("Refund {} confirmed", refund.getRefundTxHash());
        } else {
            refunds.finish(refund.getDepositTxHash(), RefundStatus.FAILED, clock.instant());
            log.error("Refund {} of deposit {} failed on the chain", refund.getRefundTxHash(),
                    refund.getDepositTxHash());
        }
    }

    private void returnDeposits() {
        for (String depositTxHash : deposits.findNotReturned()) {
            try {
                sender.send(depositTxHash, null);
            } catch (ChainUnavailableException | RefundException.Unavailable e) {
                log.warn("Deposits not returned, will retry: {}", e.getMessage());
                return;
            } catch (RuntimeException e) {
                log.error("Deposit {} could not be returned", depositTxHash, e);
            }
        }
    }
}
