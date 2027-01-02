package rs.sep.plugin.crypto.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.plugin.crypto.chain.ChainBlock;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.Transfer;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.ChainCursor;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.repository.ChainCursorRepository;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Component
public class DepositScanner {

    private static final Duration WATCH_TIME = Duration.ofDays(7);
    private static final int RESCANNED_BLOCKS = 3;
    private static final int MAX_NEW_BLOCKS = 50;

    private final ChainClient chain;
    private final CryptoPaymentRepository payments;
    private final CryptoDepositRepository deposits;
    private final ChainCursorRepository cursors;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String network;

    public DepositScanner(ChainClient chain, CryptoPaymentRepository payments, CryptoDepositRepository deposits,
                          ChainCursorRepository cursors, CryptoProperties properties,
                          PlatformTransactionManager transactionManager, Clock clock) {
        this.chain = chain;
        this.payments = payments;
        this.deposits = deposits;
        this.cursors = cursors;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.network = properties.network();
    }

    @Scheduled(fixedDelay = 5, timeUnit = TimeUnit.SECONDS)
    public void scan() {
        try {
            scanNewBlocks();
        } catch (ChainUnavailableException e) {
            log.warn("Block scan stopped, will retry: {}", e.getMessage());
        }
    }

    private void scanNewBlocks() {
        long head = chain.head();
        Map<String, UUID> watched = watchedAddresses();
        ChainCursor cursor = cursors.findById(network).orElse(null);
        if (cursor != null && head <= cursor.getLastBlock()) {
            return;
        }

        long from = head;
        long to = head;
        if (cursor != null && !watched.isEmpty()) {
            from = Math.max(0, cursor.getLastBlock() - RESCANNED_BLOCKS + 1);
            to = Math.min(head, cursor.getLastBlock() + MAX_NEW_BLOCKS);
        }
        for (long number = from; number <= to; number++) {
            ChainBlock block = chain.block(number);
            tx.executeWithoutResult(status -> save(block, watched));
        }
    }

    private Map<String, UUID> watchedAddresses() {
        return payments.findByCreatedAtAfter(clock.instant().minus(WATCH_TIME)).stream()
                .collect(Collectors.toMap(CryptoPayment::getAddress, CryptoPayment::getAttemptId));
    }

    private void save(ChainBlock block, Map<String, UUID> watched) {
        for (Transfer transfer : block.transfers()) {
            UUID attemptId = watched.get(transfer.to().toLowerCase(Locale.ROOT));
            if (attemptId == null || transfer.wei().signum() == 0) {
                continue;
            }
            int inserted = deposits.insertIfAbsent(transfer.txHash(), attemptId,
                    transfer.from().toLowerCase(Locale.ROOT), transfer.wei(), block.number(), block.time(),
                    clock.instant());
            if (inserted == 1) {
                log.info("Deposit {} for attempt {} seen in block {}", transfer.txHash(), attemptId, block.number());
            }
        }
        cursors.advance(network, block.number(), block.time());
    }
}
