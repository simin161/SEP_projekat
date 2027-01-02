package rs.sep.plugin.crypto.chain;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import rs.sep.plugin.crypto.config.CryptoProperties;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Web3jChainClientTest {

    private static final Pattern METHOD = Pattern.compile("\"method\":\"(\\w+)\"");
    private static final String TX_HASH = "0x" + "a1".repeat(32);
    private static final String BLOCK = """
            {"number":"0xbe17de","timestamp":"0x6b36b280","hash":"0x01","transactions":[
              {"hash":"%s","from":"0x1111111111111111111111111111111111111111",
               "to":"0xF39FD6E51AAD88F6F4CE6AB8827279CFFFB92266","value":"0x1fa95f5a73000","type":"0x2"},
              {"hash":"0x02","from":"0x2222222222222222222222222222222222222222","to":null,"value":"0x0","type":"0x0"}
            ]}""".formatted(TX_HASH);

    private final Map<String, String> results = new ConcurrentHashMap<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile int httpStatus = 200;
    private HttpServer server;
    private Web3jChainClient client;

    @BeforeEach
    void setUp() throws IOException {
        results.put("eth_chainId", "\"0xaa36a7\"");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Matcher matcher = METHOD.matcher(request);
            String method = matcher.find() ? matcher.group(1) : "";
            calls.add(method);
            bodies.add(request);
            String result = results.getOrDefault(method, "null");
            String body = result.startsWith("error:")
                    ? "{\"jsonrpc\":\"2.0\",\"id\":1,\"error\":{\"code\":-32005,\"message\":\"" + result.substring(6) + "\"}}"
                    : "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":" + result + "}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(httpStatus, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = clientFor("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        client.close();
        server.stop(0);
    }

    private static Web3jChainClient clientFor(String url) {
        return new Web3jChainClient(new CryptoProperties(url, 11155111L, 3, Duration.ofMinutes(2),
                Duration.ofMinutes(1), ""));
    }

    @Test
    void readsHead() {
        results.put("eth_blockNumber", "\"0xbe17de\"");

        assertThat(client.head()).isEqualTo(12457950L);
    }

    @Test
    void parsesBlockWithContractCreation() {
        results.put("eth_getBlockByNumber", BLOCK);

        ChainBlock block = client.block(12457950L);

        assertThat(block).isEqualTo(new ChainBlock(12457950L, Instant.ofEpochSecond(0x6b36b280L),
                List.of(new Transfer(TX_HASH, "0x1111111111111111111111111111111111111111",
                        "0xF39FD6E51AAD88F6F4CE6AB8827279CFFFB92266", new BigInteger("1fa95f5a73000", 16)))));
    }

    @Test
    void blockThatNodeDoesNotHaveYetIsUnavailable() {
        assertThatThrownBy(() -> client.block(12457950L)).isInstanceOf(ChainUnavailableException.class);
    }

    @Test
    void readsReceiptOfSuccessfulAndFailedTransaction() {
        results.put("eth_getTransactionReceipt", receipt("0x1"));
        assertThat(client.receipt(TX_HASH)).contains(new TxReceipt(12457950L, true));

        results.put("eth_getTransactionReceipt", receipt("0x0"));
        assertThat(client.receipt(TX_HASH)).contains(new TxReceipt(12457950L, false));
    }

    @Test
    void missingReceiptIsEmpty() {
        assertThat(client.receipt(TX_HASH)).isEmpty();
    }

    @Test
    void wrongChainIdIsRefused() {
        results.put("eth_chainId", "\"0x1\"");
        results.put("eth_blockNumber", "\"0x10\"");

        assertThatThrownBy(client::head)
                .isInstanceOf(ChainUnavailableException.class)
                .hasMessage("RPC node is on chain 1, expected 11155111");
        assertThat(calls).containsOnly("eth_chainId");
    }

    @Test
    void chainIdIsCheckedOnlyOnce() {
        results.put("eth_blockNumber", "\"0x10\"");

        client.head();
        client.head();

        assertThat(calls).containsExactly("eth_chainId", "eth_blockNumber", "eth_blockNumber");
    }

    @Test
    void rpcErrorAndHttpErrorAreUnavailable() {
        results.put("eth_blockNumber", "error:limit exceeded");
        assertThatThrownBy(client::head).isInstanceOf(ChainUnavailableException.class);

        httpStatus = 503;
        assertThatThrownBy(client::head).isInstanceOf(ChainUnavailableException.class);
    }

    @Test
    void nodeThatIsDownIsUnavailable() {
        server.stop(0);

        assertThatThrownBy(client::head).isInstanceOf(ChainUnavailableException.class);
    }

    @Test
    void missingUrlIsUnavailable() {
        Web3jChainClient withoutUrl = clientFor("");

        assertThatThrownBy(withoutUrl::head)
                .isInstanceOf(ChainUnavailableException.class)
                .hasMessage("sep.crypto.rpc-url is not set");
        withoutUrl.close();
    }

    @Test
    void readsPendingNonce() {
        results.put("eth_getTransactionCount", "\"0x7\"");

        assertThat(client.pendingNonce("0xabc")).isEqualTo(7);
        assertThat(bodies.getLast()).contains("\"0xabc\",\"pending\"");
    }

    @Test
    void maxFeeLeavesRoomForBaseFeeToDouble() {
        results.put("eth_maxPriorityFeePerGas", "\"0x3e8\"");
        results.put("eth_getBlockByNumber", "{\"number\":\"0x10\",\"baseFeePerGas\":\"0x2710\",\"transactions\":[]}");

        assertThat(client.fees()).isEqualTo(new Fees(BigInteger.valueOf(1_000), BigInteger.valueOf(21_000)));
    }

    @Test
    void broadcastsSignedTransaction() {
        results.put("eth_sendRawTransaction", "\"" + TX_HASH + "\"");

        client.broadcast("0x02f8");

        assertThat(bodies.getLast()).contains("\"eth_sendRawTransaction\"", "\"0x02f8\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"already known", "AlreadyKnown", "Known transaction"})
    void transactionThatNodeAlreadyHasIsNotAnError(String message) {
        results.put("eth_sendRawTransaction", "error:" + message);

        assertThatCode(() -> client.broadcast("0x02f8")).doesNotThrowAnyException();
    }

    @Test
    void refusedTransactionIsUnavailable() {
        results.put("eth_sendRawTransaction", "error:insufficient funds for gas");

        assertThatThrownBy(() -> client.broadcast("0x02f8"))
                .isInstanceOf(ChainUnavailableException.class)
                .hasMessage("eth_sendRawTransaction failed: insufficient funds for gas");
    }

    private static String receipt(String status) {
        return "{\"transactionHash\":\"" + TX_HASH + "\",\"blockNumber\":\"0xbe17de\",\"status\":\"" + status + "\"}";
    }
}
