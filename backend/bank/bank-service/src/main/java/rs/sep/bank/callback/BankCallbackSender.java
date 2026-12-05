package rs.sep.bank.callback;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClient;
import rs.sep.bank.dto.PaymentCallbackDTO;

@Slf4j
@Component
public class BankCallbackSender {

    private static final String CALLBACK_PATH = "/api/v1/bank/callbacks";

    private final RestClient restClient = RestClient.create();
    private final String callbackUrl;

    public BankCallbackSender(@Value("${sep.psp.callback-url}") String baseUrl) {
        this.callbackUrl = baseUrl + CALLBACK_PATH;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(PaymentCallbackDTO callback) {
        try {
            restClient.post()
                    .uri(callbackUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(callback)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Callback sent: paymentId={}, status={}", callback.paymentId(), callback.status());
        } catch (Exception e) {
            log.warn("Callback failed: paymentId={}, status={}, reason={}",
                    callback.paymentId(), callback.status(), e.getMessage());
        }
    }
}