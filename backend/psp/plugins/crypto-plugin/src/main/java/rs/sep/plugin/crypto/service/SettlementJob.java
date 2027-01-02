package rs.sep.plugin.crypto.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.TxReceipt;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.ChainCursor;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.DepositStatus;
import rs.sep.plugin.crypto.repository.ChainCursorRepository;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class SettlementJob {

    private static final Duration DROP_AFTER = Duration.ofMinutes(10);

    private final ChainClient chain;
    private final CryptoDepositRepository deposits;
    private final CryptoPaymentRepository payments;
    private final ChainCursorRepository cursors;
    private final SettlementService settlement;
    private final CryptoProperties properties;
    private final Clock clock;

    @Scheduled(fixedDelay = 5, timeUnit = TimeUnit.SECONDS)
    public void run() {
        settleDeposits();
        expireAttempts();
    }

    private void settleDeposits() {
        List<CryptoDeposit> seen = deposits.findByStatusOrderByBlockNumber(DepositStatus.SEEN);
        if (seen.isEmpty()) {
            return;
        }
        long head;
        try {
            head = chain.head();
        } catch (ChainUnavailableException e) {
            log.warn("Deposits not checked, will retry: {}", e.getMessage());
            return;
        }
        for (CryptoDeposit deposit : seen) {
            try {
                check(deposit, head);
            } catch (ChainUnavailableException e) {
                log.warn("Deposit {} not checked, will retry: {}", deposit.getTxHash(), e.getMessage());
            } catch (RuntimeException e) {
                log.error("Deposit {} could not be settled", deposit.getTxHash(), e);
            }
        }
    }

    private void check(CryptoDeposit deposit, long head) {
        Optional<TxReceipt> receipt = chain.receipt(deposit.getTxHash());
        if (receipt.isEmpty()) {
            if (deposit.getCreatedAt().plus(DROP_AFTER).isBefore(clock.instant())) {
                settlement.drop(deposit.getTxHash());
            }
            return;
        }
        long confirmations = head - receipt.get().blockNumber() + 1;
        if (confirmations >= properties.requiredConfirmations()) {
            settlement.settle(deposit.getTxHash(), receipt.get().succeeded());
        }
    }

    private void expireAttempts() {
        Optional<ChainCursor> cursor = cursors.findById(properties.network());
        if (cursor.isEmpty()) {
            return;
        }
        for (UUID attemptId : payments.findExpired(cursor.get().getLastBlockTime())) {
            try {
                settlement.expire(attemptId);
            } catch (RuntimeException e) {
                log.error("Attempt {} could not be expired", attemptId, e);
            }
        }
    }
}
