package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import rs.sep.psp.client.WebhookClient;
import rs.sep.psp.dto.request.AttemptResultDTO;
import rs.sep.psp.model.Payment;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class AttemptResultListener {

    private final PaymentService paymentService;
    private final JsonMapper jsonMapper;
    private final WebhookClient webhookClient;

    @KafkaListener(topics = "${sep.kafka.attempt-results-topic}")
    public void onResult(String message, Acknowledgment acknowledgment) {
        log.info("Attempt result received: {}", message);
        AttemptResultDTO result = jsonMapper.readValue(message, AttemptResultDTO.class);

        Optional<Payment> succeeded = paymentService.applyResult(result);
        if (succeeded.isPresent()) {
            log.info("Payment {} SUCCEEDED", succeeded.get().getId());
            webhookClient.send(succeeded.get(), "payment.succeeded");
        }
        acknowledgment.acknowledge();
    }
}