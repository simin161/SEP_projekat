package rs.sep.plugin.crypto.chain;

import java.util.Optional;

public interface ChainClient {

    long head();

    ChainBlock block(long number);

    Optional<TxReceipt> receipt(String txHash);

    long pendingNonce(String address);

    Fees fees();

    void broadcast(String signedTx);
}
