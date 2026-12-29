package rs.sep.plugin.crypto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "sep.crypto")
public record CryptoProperties(
        String rpcUrl,
        @DefaultValue("11155111") long chainId,
        @DefaultValue("3") int requiredConfirmations,
        @DefaultValue("2m") Duration payMargin,
        @DefaultValue("1m") Duration minPayTime,
        @DefaultValue("") String refundPrivateKey
) {

    @Override
    public String toString() {
        return "CryptoProperties[chainId=" + chainId
                + ", requiredConfirmations=" + requiredConfirmations + "]";
    }
}
