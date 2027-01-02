package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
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

import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DepositScannerTest {

    private static final String NETWORK = "eip155:11155111";
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final Instant BLOCK_TIME = Instant.parse("2027-01-01T11:59:48Z");
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final String ADDRESS = "0xf39fd6e51aad88f6f4ce6ab8827279cfffb92266";
    private static final String SENDER = "0xABCDEF1111111111111111111111111111111111";
    private static final BigInteger WEI = new BigInteger("670000000000000");

    private ChainClient chain;
    private CryptoPaymentRepository payments;
    private CryptoDepositRepository deposits;
    private ChainCursorRepository cursors;
    private DepositScanner scanner;

    @BeforeEach
    void setUp() {
        chain = mock(ChainClient.class);
        payments = mock(CryptoPaymentRepository.class);
        deposits = mock(CryptoDepositRepository.class);
        cursors = mock(ChainCursorRepository.class);
        given(chain.block(anyLong())).willAnswer(call -> block(call.getArgument(0)));
        given(payments.findByCreatedAtAfter(NOW.minus(Duration.ofDays(7)))).willReturn(List.of(
                CryptoPayment.builder().attemptId(ATTEMPT).address(ADDRESS).build()));
        CryptoProperties properties = new CryptoProperties("", 11155111L, 3, Duration.ofMinutes(2),
                Duration.ofMinutes(1), "");
        scanner = new DepositScanner(chain, payments, deposits, cursors, properties,
                mock(PlatformTransactionManager.class), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ChainBlock block(long number, Transfer... transfers) {
        return new ChainBlock(number, BLOCK_TIME, List.of(transfers));
    }

    private void cursorAt(long block) {
        given(cursors.findById(NETWORK)).willReturn(Optional.of(new ChainCursor(NETWORK, block, BLOCK_TIME)));
    }

    private List<Long> readBlocks() {
        return mockingDetails(chain).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("block"))
                .map(call -> (Long) call.getArgument(0))
                .toList();
    }

    private static List<Long> range(long from, long to) {
        return LongStream.rangeClosed(from, to).boxed().toList();
    }

    @Test
    void savesTransferToOurAddress() {
        cursorAt(100);
        given(chain.head()).willReturn(101L);
        given(chain.block(101)).willReturn(block(101,
                new Transfer("0xaa", SENDER, "0xF39FD6E51AAD88F6F4CE6AB8827279CFFFB92266", WEI)));

        scanner.scan();

        verify(deposits).insertIfAbsent("0xaa", ATTEMPT, SENDER.toLowerCase(), WEI, 101, BLOCK_TIME, NOW);
        verify(cursors).advance(NETWORK, 101, BLOCK_TIME);
    }

    @Test
    void ignoresOtherTransfersAndZeroValue() {
        cursorAt(100);
        given(chain.head()).willReturn(101L);
        given(chain.block(101)).willReturn(block(101,
                new Transfer("0xaa", SENDER, "0x70997970c51812dc3a010c7d01b50e0d17dc79c8", WEI),
                new Transfer("0xbb", SENDER, ADDRESS, BigInteger.ZERO)));

        scanner.scan();

        verifyNoInteractions(deposits);
    }

    @Test
    void rescansLastThreeBlocks() {
        cursorAt(100);
        given(chain.head()).willReturn(101L);

        scanner.scan();

        assertThat(readBlocks()).isEqualTo(range(98, 101));
    }

    @Test
    void readsAtMostFiftyNewBlocks() {
        cursorAt(100);
        given(chain.head()).willReturn(1000L);

        scanner.scan();

        assertThat(readBlocks()).isEqualTo(range(98, 150));
    }

    @Test
    void readsNothingWithoutNewBlock() {
        cursorAt(100);
        given(chain.head()).willReturn(100L);

        scanner.scan();

        assertThat(readBlocks()).isEmpty();
        verify(cursors, never()).advance(any(), anyLong(), any());
    }

    @Test
    void stopsOnRpcErrorAndKeepsCursorAtLastReadBlock() {
        cursorAt(100);
        given(chain.head()).willReturn(103L);
        given(chain.block(102)).willThrow(new ChainUnavailableException("timeout"));

        scanner.scan();

        verify(cursors).advance(NETWORK, 101, BLOCK_TIME);
        verify(cursors, never()).advance(eq(NETWORK), eq(102L), any());
        assertThat(readBlocks()).doesNotContain(103L);
    }

    @Test
    void jumpsToHeadWhenNothingIsWatched() {
        cursorAt(100);
        given(chain.head()).willReturn(1000L);
        given(payments.findByCreatedAtAfter(any())).willReturn(List.of());

        scanner.scan();

        assertThat(readBlocks()).containsExactly(1000L);
        verify(cursors).advance(NETWORK, 1000, BLOCK_TIME);
    }

    @Test
    void startsFromHeadWithoutCursor() {
        given(cursors.findById(NETWORK)).willReturn(Optional.empty());
        given(chain.head()).willReturn(1000L);

        scanner.scan();

        assertThat(readBlocks()).containsExactly(1000L);
        verify(cursors).advance(NETWORK, 1000, BLOCK_TIME);
    }

    @Test
    void readsHeadBeforeAddresses() {
        cursorAt(100);
        given(chain.head()).willReturn(101L);

        scanner.scan();

        InOrder order = inOrder(chain, payments);
        order.verify(chain).head();
        order.verify(payments).findByCreatedAtAfter(any());
    }
}
