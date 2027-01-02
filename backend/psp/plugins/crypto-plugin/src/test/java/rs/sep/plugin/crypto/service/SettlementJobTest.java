package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SettlementJobTest {

    private static final String NETWORK = "eip155:11155111";
    private static final Instant NOW = Instant.parse("2027-01-02T12:30:00Z");
    private static final Instant LAST_BLOCK_TIME = Instant.parse("2027-01-02T12:20:00Z");
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID OTHER = UUID.fromString("6f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");

    private ChainClient chain;
    private CryptoDepositRepository deposits;
    private CryptoPaymentRepository payments;
    private ChainCursorRepository cursors;
    private SettlementService settlement;
    private SettlementJob job;

    @BeforeEach
    void setUp() {
        chain = mock(ChainClient.class);
        deposits = mock(CryptoDepositRepository.class);
        payments = mock(CryptoPaymentRepository.class);
        cursors = mock(ChainCursorRepository.class);
        settlement = mock(SettlementService.class);
        CryptoProperties properties = new CryptoProperties("", 11155111L, 3, Duration.ofMinutes(2),
                Duration.ofMinutes(1), "");
        job = new SettlementJob(chain, deposits, payments, cursors, settlement, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void seen(CryptoDeposit... seen) {
        given(deposits.findByStatusOrderByBlockNumber(DepositStatus.SEEN)).willReturn(List.of(seen));
    }

    private static CryptoDeposit deposit(String txHash, Instant createdAt) {
        return new CryptoDeposit(txHash, ATTEMPT, "0xbb", BigInteger.ONE, 100, createdAt, DepositStatus.SEEN,
                createdAt);
    }

    private static CryptoDeposit deposit(String txHash) {
        return deposit(txHash, NOW.minusSeconds(30));
    }

    @Test
    void waitsForThreeConfirmations() {
        seen(deposit("0xaa"));
        given(chain.receipt("0xaa")).willReturn(Optional.of(new TxReceipt(100, true)));
        given(chain.head()).willReturn(101L, 102L);

        job.run();
        verify(settlement, never()).settle(any(), anyBoolean());

        job.run();
        verify(settlement).settle("0xaa", true);
    }

    @Test
    void confirmationsAreCountedFromBlockInReceiptAfterReorganization() {
        seen(deposit("0xaa"));
        given(chain.receipt("0xaa")).willReturn(Optional.of(new TxReceipt(103, true)));
        given(chain.head()).willReturn(104L);

        job.run();

        verify(settlement, never()).settle(any(), anyBoolean());
    }

    @Test
    void failedTransactionIsPassedOn() {
        seen(deposit("0xaa"));
        given(chain.receipt("0xaa")).willReturn(Optional.of(new TxReceipt(100, false)));
        given(chain.head()).willReturn(102L);

        job.run();

        verify(settlement).settle("0xaa", false);
    }

    @Test
    void oneBadDepositDoesNotStopOthers() {
        seen(deposit("0xaa"), deposit("0xcc"), deposit("0xdd"));
        given(chain.head()).willReturn(102L);
        given(chain.receipt("0xaa")).willThrow(new ChainUnavailableException("timeout"));
        given(chain.receipt("0xcc")).willReturn(Optional.of(new TxReceipt(100, true)));
        given(chain.receipt("0xdd")).willReturn(Optional.of(new TxReceipt(100, true)));
        willThrow(new IllegalStateException("database")).given(settlement).settle("0xcc", true);

        job.run();

        verify(settlement).settle("0xdd", true);
    }

    @Test
    void dropsDepositMissingForTenMinutes() {
        seen(deposit("0xaa", NOW.minus(Duration.ofMinutes(10))),
                deposit("0xcc", NOW.minus(Duration.ofMinutes(10)).minusSeconds(1)));
        given(chain.receipt(any())).willReturn(Optional.empty());

        job.run();

        verify(settlement, never()).drop("0xaa");
        verify(settlement).drop("0xcc");
    }

    @Test
    void doesNotCallNodeWithoutDeposits() {
        seen();

        job.run();

        verifyNoInteractions(chain);
    }

    @Test
    void doesNotExpireBeforeScannerPassedDeadline() {
        given(cursors.findById(NETWORK)).willReturn(Optional.of(new ChainCursor(NETWORK, 100, LAST_BLOCK_TIME)));
        given(payments.findExpired(LAST_BLOCK_TIME)).willReturn(List.of(ATTEMPT));

        job.run();

        verify(payments).findExpired(eq(LAST_BLOCK_TIME));
        verify(payments, never()).findExpired(eq(NOW));
        verify(settlement).expire(ATTEMPT);
    }

    @Test
    void doesNotExpireBeforeFirstBlockIsRead() {
        given(cursors.findById(NETWORK)).willReturn(Optional.empty());

        job.run();

        verifyNoInteractions(payments, settlement);
    }

    @Test
    void oneBadExpiryDoesNotStopOthers() {
        given(cursors.findById(NETWORK)).willReturn(Optional.of(new ChainCursor(NETWORK, 100, LAST_BLOCK_TIME)));
        given(payments.findExpired(LAST_BLOCK_TIME)).willReturn(List.of(ATTEMPT, OTHER));
        willThrow(new IllegalStateException("database")).given(settlement).expire(ATTEMPT);

        job.run();

        verify(settlement).expire(OTHER);
    }

    @Test
    void nodeDownDoesNotStopExpiry() {
        seen(deposit("0xaa"));
        given(chain.head()).willThrow(new ChainUnavailableException("timeout"));
        given(cursors.findById(NETWORK)).willReturn(Optional.of(new ChainCursor(NETWORK, 100, LAST_BLOCK_TIME)));
        given(payments.findExpired(LAST_BLOCK_TIME)).willReturn(List.of(OTHER));

        job.run();

        verify(settlement).expire(OTHER);
    }
}
