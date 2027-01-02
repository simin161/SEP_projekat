package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.TxReceipt;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.RefundStatus;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoRefundRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class RefundJobTest {

    private static final Instant NOW = Instant.parse("2027-01-02T12:30:00Z");

    private ChainClient chain;
    private CryptoDepositRepository deposits;
    private CryptoRefundRepository refunds;
    private RefundSender sender;
    private RefundJob job;

    @BeforeEach
    void setUp() {
        chain = mock(ChainClient.class);
        deposits = mock(CryptoDepositRepository.class);
        refunds = mock(CryptoRefundRepository.class);
        sender = mock(RefundSender.class);
        job = new RefundJob(chain, deposits, refunds, sender, new CryptoProperties("", 11155111L, 3,
                Duration.ofMinutes(2), Duration.ofMinutes(1), ""), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void sent(String... names) {
        given(refunds.findByStatusOrderByNonce(RefundStatus.SENT)).willReturn(List.of(names).stream()
                .map(name -> CryptoRefund.builder().depositTxHash("deposit-" + name).refundTxHash("refund-" + name)
                        .signedTx("signed-" + name).status(RefundStatus.SENT).build())
                .toList());
    }

    private void receipt(String name, long block, boolean succeeded) {
        given(chain.receipt("refund-" + name)).willReturn(Optional.of(new TxReceipt(block, succeeded)));
    }

    @Test
    void lateDepositIsReturnedWithoutPspRequest() {
        given(deposits.findNotReturned()).willReturn(List.of("0xaa"));

        job.run();

        verify(sender).send("0xaa", null);
    }

    @Test
    void oneBadDepositDoesNotStopOthers() {
        given(deposits.findNotReturned()).willReturn(List.of("0xaa", "0xcc"));
        given(sender.send("0xaa", null)).willThrow(new IllegalStateException("database"));

        job.run();

        verify(sender).send("0xcc", null);
    }

    @Test
    void stopsReturningWhenNodeOrWalletIsUnavailable() {
        given(deposits.findNotReturned()).willReturn(List.of("0xaa", "0xcc"));
        given(sender.send("0xaa", null))
                .willThrow(new ChainUnavailableException("timeout"))
                .willThrow(new RefundException.Unavailable("Refund wallet is not configured"));

        job.run();
        job.run();

        verify(sender, never()).send("0xcc", null);
    }

    @Test
    void refundIsConfirmedAfterThreeBlocks() {
        sent("a");
        receipt("a", 100, true);
        given(chain.head()).willReturn(101L, 102L);

        job.run();
        verify(refunds, never()).finish(any(), any(), any());

        job.run();
        verify(refunds).finish("deposit-a", RefundStatus.CONFIRMED, NOW);
        verify(chain, never()).broadcast(any());
    }

    @Test
    void failedTransactionIsMarkedAndNotSentAgain() {
        sent("a");
        receipt("a", 100, false);
        given(chain.head()).willReturn(102L);

        job.run();

        verify(refunds).finish("deposit-a", RefundStatus.FAILED, NOW);
        verify(chain, never()).broadcast(any());
    }

    @Test
    void missingReceiptRebroadcastsSameTransaction() {
        sent("a");
        given(chain.receipt("refund-a")).willReturn(Optional.empty());

        job.run();

        verify(chain).broadcast("signed-a");
        verifyNoInteractions(sender);
    }

    @Test
    void oneBadRefundDoesNotStopOthers() {
        sent("a", "b");
        given(chain.head()).willReturn(102L);
        given(chain.receipt("refund-a")).willThrow(new ChainUnavailableException("timeout"));
        receipt("b", 100, true);

        job.run();

        verify(refunds).finish("deposit-b", RefundStatus.CONFIRMED, NOW);
    }

    @Test
    void doesNotCallNodeWithoutWork() {
        job.run();

        verifyNoInteractions(chain, sender);
    }
}
