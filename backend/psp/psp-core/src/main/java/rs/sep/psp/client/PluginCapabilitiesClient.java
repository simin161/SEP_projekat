package rs.sep.psp.client;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import rs.sep.psp.exception.ValidationException;

import java.time.Duration;

@Component
public class PluginCapabilitiesClient {

    static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final RestClient restClient;

    public PluginCapabilitiesClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(TIMEOUT);
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public PluginCapabilities fetch(String baseUrl) {
        String url = baseUrl.endsWith("/") ? baseUrl + "capabilities" : baseUrl + "/capabilities";
        PluginCapabilities capabilities;
        try {
            capabilities = restClient.get().uri(url).retrieve().body(PluginCapabilities.class);
        } catch (ResourceAccessException | RestClientResponseException e) {
            throw new ValidationException("plugin.unreachable", "The plug-in did not answer correctly at " + url);
        } catch (RestClientException e) {
            throw invalidContract();
        }
        if (capabilities == null) {
            throw invalidContract();
        }
        return capabilities;
    }

    private static ValidationException invalidContract() {
        return new ValidationException("plugin.invalidContract", "The plug-in's /capabilities answer is not valid");
    }
}
