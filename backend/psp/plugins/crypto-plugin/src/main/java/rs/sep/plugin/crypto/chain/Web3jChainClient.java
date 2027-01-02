package rs.sep.plugin.crypto.chain;

import jakarta.annotation.PreDestroy;
import okhttp3.OkHttpClient;
import org.springframework.stereotype.Component;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.Response;
import org.web3j.protocol.core.methods.response.EthBlock;
import org.web3j.protocol.core.methods.response.EthSendTransaction;
import org.web3j.protocol.exceptions.ClientConnectionException;
import org.web3j.protocol.http.HttpService;
import rs.sep.plugin.crypto.config.CryptoProperties;

import java.io.IOException;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
public class Web3jChainClient implements ChainClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(8);

    private final CryptoProperties properties;
    private final Web3j web3j;
    private volatile boolean networkChecked;

    public Web3jChainClient(CryptoProperties properties) {
        this.properties = properties;
        this.web3j = Web3j.build(new HttpService(properties.rpcUrl(), new OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT)
                .readTimeout(READ_TIMEOUT)
                .build()));
    }

    @Override
    public long head() {
        return call(web3j.ethBlockNumber()).getBlockNumber().longValueExact();
    }

    @Override
    public ChainBlock block(long number) {
        DefaultBlockParameter parameter = DefaultBlockParameter.valueOf(BigInteger.valueOf(number));
        EthBlock.Block block = call(web3j.ethGetBlockByNumber(parameter, true)).getBlock();
        if (block == null) {
            throw new ChainUnavailableException("Block " + number + " is not available yet");
        }
        List<Transfer> transfers = block.getTransactions().stream()
                .map(result -> ((EthBlock.TransactionObject) result).get())
                .filter(tx -> tx.getTo() != null)
                .map(tx -> new Transfer(tx.getHash(), tx.getFrom(), tx.getTo(), tx.getValue()))
                .toList();
        return new ChainBlock(number, Instant.ofEpochSecond(block.getTimestamp().longValueExact()), transfers);
    }

    @Override
    public Optional<TxReceipt> receipt(String txHash) {
        return call(web3j.ethGetTransactionReceipt(txHash)).getTransactionReceipt()
                .map(receipt -> new TxReceipt(receipt.getBlockNumber().longValueExact(), receipt.isStatusOK()));
    }

    @Override
    public long pendingNonce(String address) {
        return call(web3j.ethGetTransactionCount(address, DefaultBlockParameterName.PENDING))
                .getTransactionCount().longValueExact();
    }

    @Override
    public Fees fees() {
        BigInteger tip = call(web3j.ethMaxPriorityFeePerGas()).getMaxPriorityFeePerGas();
        BigInteger baseFee = call(web3j.ethGetBlockByNumber(DefaultBlockParameterName.LATEST, false))
                .getBlock().getBaseFeePerGas();
        return new Fees(tip, baseFee.multiply(BigInteger.TWO).add(tip));
    }

    @Override
    public void broadcast(String signedTx) {
        checkNetwork();
        Request<?, EthSendTransaction> request = web3j.ethSendRawTransaction(signedTx);
        EthSendTransaction response = execute(request);
        if (response.hasError() && !isAlreadyKnown(response.getError().getMessage())) {
            throw failure(request, response);
        }
    }

    private static boolean isAlreadyKnown(String message) {
        String text = message.toLowerCase(Locale.ROOT).replace(" ", "");
        return text.contains("alreadyknown") || text.contains("knowntransaction");
    }

    @PreDestroy
    void close() {
        web3j.shutdown();
    }

    private <T extends Response<?>> T call(Request<?, T> request) {
        checkNetwork();
        return send(request);
    }

    private void checkNetwork() {
        if (networkChecked) {
            return;
        }
        if (properties.rpcUrl() == null || properties.rpcUrl().isBlank()) {
            throw new ChainUnavailableException("sep.crypto.rpc-url is not set");
        }
        BigInteger chainId = send(web3j.ethChainId()).getChainId();
        if (!chainId.equals(BigInteger.valueOf(properties.chainId()))) {
            throw new ChainUnavailableException(
                    "RPC node is on chain " + chainId + ", expected " + properties.chainId());
        }
        networkChecked = true;
    }

    private static <T extends Response<?>> T send(Request<?, T> request) {
        T response = execute(request);
        if (response.hasError()) {
            throw failure(request, response);
        }
        return response;
    }

    private static <T extends Response<?>> T execute(Request<?, T> request) {
        try {
            return request.send();
        } catch (IOException | ClientConnectionException e) {
            throw new ChainUnavailableException(request.getMethod() + " failed", e);
        }
    }

    private static ChainUnavailableException failure(Request<?, ?> request, Response<?> response) {
        return new ChainUnavailableException(request.getMethod() + " failed: " + response.getError().getMessage());
    }
}
