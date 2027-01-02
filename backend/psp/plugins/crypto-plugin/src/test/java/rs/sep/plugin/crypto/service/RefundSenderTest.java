package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.web3j.crypto.Hash;
import org.web3j.crypto.SignedRawTransaction;
import org.web3j.crypto.TransactionDecoder;
import org.web3j.crypto.transaction.type.Transaction1559;
import rs.sep.plugin.crypto.chain.ChainClient;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.chain.Fees;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.DepositStatus;
import rs.sep.plugin.crypto.model.RefundStatus;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoRefundRepository;

import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class RefundSenderTest {

    private static final String KEY = "1".repeat(64);
    private static final String WALLET = "0x19e7e376e7c213b7e7e7e46cc70a5dd086daff2a";
    private static final String DEPOSIT = "0x" + "aa".repeat(32);
    private static final String BUYER = "0x70997970c51812dc3a010c7d01b50e0d17dc79c8";
    private static final BigInteger WEI = new BigInteger("670000000000001");
    private static final UUID REFUND = UUID.fromString("7f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");

    private ChainClient chain;
    private CryptoDepositRepository deposits;
    private CryptoRefundRepository refunds;
    private PlatformTransactionManager transactions;
    private RefundSender sender;

    @BeforeEach
    void setUp() {
        chain = mock(ChainClient.class);
        deposits = mock(CryptoDepositRepository.class);
        refunds = mock(CryptoRefundRepository.class);
        transactions = mock(PlatformTransactionManager.class);
        sender = senderWithKey(KEY);
        given(deposits.findById(DEPOSIT)).willReturn(Optional.of(new CryptoDeposit(DEPOSIT, UUID.randomUUID(), BUYER,
                WEI, 100, Instant.EPOCH, DepositStatus.ACCEPTED, Instant.EPOCH)));
        given(refunds.findById(DEPOSIT)).willReturn(Optional.empty());
        given(refunds.findLastNonce(WALLET)).willReturn(Optional.empty());
        given(chain.pendingNonce(WALLET)).willReturn(5L);
        given(chain.fees()).willReturn(new Fees(BigInteger.valueOf(1_000), BigInteger.valueOf(21_000)));
    }

    private RefundSender senderWithKey(String key) {
        return new RefundSender(chain, deposits, refunds, new CryptoProperties("", 11155111L, 3,
                Duration.ofMinutes(2), Duration.ofMinutes(1), key), transactions);
    }

    private CryptoRefund saved() {
        ArgumentCaptor<CryptoRefund> captor = ArgumentCaptor.forClass(CryptoRefund.class);
        verify(refunds).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void returnsFullDepositToSender() throws Exception {
        CryptoRefund refund = sender.send(DEPOSIT, REFUND);

        assertThat(saved()).isSameAs(refund);
        assertThat(refund.getDepositTxHash()).isEqualTo(DEPOSIT);
        assertThat(refund.getRefundId()).isEqualTo(REFUND);
        assertThat(refund.getWallet()).isEqualTo(WALLET);
        assertThat(refund.getRecipient()).isEqualTo(BUYER);
        assertThat(refund.getWei()).isEqualTo(WEI);
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.SENT);

        SignedRawTransaction signed = (SignedRawTransaction) TransactionDecoder.decode(refund.getSignedTx());
        assertThat(signed.getFrom()).isEqualToIgnoringCase(WALLET);
        assertThat(signed.getTo()).isEqualToIgnoringCase(BUYER);
        assertThat(signed.getValue()).isEqualTo(WEI);
        assertThat(signed.getNonce()).isEqualTo(5);
        Transaction1559 transaction = (Transaction1559) signed.getTransaction();
        assertThat(transaction.getChainId()).isEqualTo(11155111L);
        assertThat(transaction.getMaxPriorityFeePerGas()).isEqualTo(1_000);
        assertThat(transaction.getMaxFeePerGas()).isEqualTo(21_000);
    }

    @Test
    void transactionHashIsKnownBeforeSending() {
        CryptoRefund refund = sender.send(DEPOSIT, REFUND);

        assertThat(refund.getRefundTxHash()).isEqualTo(Hash.sha3(refund.getSignedTx()));
    }

    @Test
    void savesBeforeBroadcast() {
        CryptoRefund refund = sender.send(DEPOSIT, REFUND);

        InOrder order = inOrder(refunds, transactions, chain);
        order.verify(refunds).lock();
        order.verify(refunds).findById(DEPOSIT);
        order.verify(refunds).saveAndFlush(refund);
        order.verify(transactions).commit(any());
        order.verify(chain).broadcast(refund.getSignedTx());
    }

    @Test
    void repeatedRequestDoesNotSignSecondTransaction() {
        CryptoRefund existing = CryptoRefund.builder().depositTxHash(DEPOSIT).build();
        given(refunds.findById(DEPOSIT)).willReturn(Optional.of(existing));

        assertThat(sender.send(DEPOSIT, UUID.randomUUID())).isSameAs(existing);

        verify(refunds, never()).saveAndFlush(any());
        verifyNoInteractions(chain);
    }

    @Test
    void requestThatWaitedForLockUsesRefundOfTheFirstOne() {
        CryptoRefund existing = CryptoRefund.builder().depositTxHash(DEPOSIT).build();
        given(refunds.findById(DEPOSIT)).willReturn(Optional.empty(), Optional.of(existing));

        assertThat(sender.send(DEPOSIT, REFUND)).isSameAs(existing);

        verify(refunds, never()).saveAndFlush(any());
        verify(chain, never()).broadcast(any());
    }

    @Test
    void broadcastFailureKeepsRefundForRetry() {
        willThrow(new ChainUnavailableException("timeout")).given(chain).broadcast(any());

        CryptoRefund refund = sender.send(DEPOSIT, REFUND);

        assertThat(refund.getStatus()).isEqualTo(RefundStatus.SENT);
        verify(transactions).commit(any());
    }

    @Test
    void nonceFollowsUnsentRefund() {
        given(refunds.findLastNonce(WALLET)).willReturn(Optional.of(6L));

        assertThat(sender.send(DEPOSIT, REFUND).getNonce()).isEqualTo(7);
    }

    @Test
    void nonceFollowsNetworkWhenItIsAhead() {
        given(refunds.findLastNonce(WALLET)).willReturn(Optional.of(2L));

        assertThat(sender.send(DEPOSIT, REFUND).getNonce()).isEqualTo(5);
    }

    @Test
    void unavailableNodeSavesNothing() {
        given(chain.pendingNonce(WALLET)).willThrow(new ChainUnavailableException("timeout"));

        assertThatThrownBy(() -> sender.send(DEPOSIT, REFUND)).isInstanceOf(ChainUnavailableException.class);

        verify(refunds, never()).saveAndFlush(any());
    }

    @Test
    void refundWithoutKeyIsUnavailable() {
        assertThatThrownBy(() -> senderWithKey("").send(DEPOSIT, REFUND))
                .isInstanceOf(RefundException.Unavailable.class)
                .hasMessage("Refund wallet is not configured");

        verifyNoInteractions(chain);
    }

    @ParameterizedTest
    @ValueSource(strings = {"my-secret-key", "0xabc123", "zz11111111111111111111111111111111111111111111111111111111111111"})
    void invalidKeyStopsStartupWithoutPrintingIt(String key) {
        assertThatThrownBy(() -> senderWithKey(key))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("sep.crypto.refund-private-key is not valid")
                .hasNoCause();
    }

    @Test
    void keyMayHavePrefix() {
        assertThat(senderWithKey("0x" + KEY).send(DEPOSIT, REFUND).getWallet()).isEqualTo(WALLET);
    }
}
