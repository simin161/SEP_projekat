package rs.sep.psp.refund;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.psp.model.enums.AttemptStatus;
import rs.sep.psp.repository.PaymentAttemptRepository;

import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class AttemptRefundJob {

    private final PaymentAttemptRepository paymentAttemptRepository;
    private final PluginRefundClient pluginRefundClient;

    @Scheduled(fixedDelay = 30000)
    public void refundAttempts() {
        List<RefundTarget> targets = paymentAttemptRepository.findRefundRequired();

        for (RefundTarget target : targets) {
            refund(target);
        }
    }

    private void refund(RefundTarget target) {
        UUID attemptId = target.attemptId();
        try {
            PluginRefundClient.Response response = pluginRefundClient.refund(
                    target.pluginBaseUrl(), new PluginRefundClient.Request(attemptId, attemptId));
            if ("SUCCEEDED".equals(response.status())) {
                paymentAttemptRepository.changeStatus(attemptId, AttemptStatus.REFUND_REQUIRED, AttemptStatus.REFUNDED);
                log.info("Attempt {} refunded", attemptId);
            }
        } catch (RuntimeException e) {
            log.warn("Refund of attempt {} failed, will try again: {}", attemptId, e.getMessage());
        }
    }
}