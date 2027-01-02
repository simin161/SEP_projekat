package rs.sep.plugin.crypto.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.plugin.crypto.dto.AttemptResultEvent;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.DepositStatus;
import rs.sep.plugin.crypto.model.OutboxEvent;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;
import rs.sep.plugin.crypto.repository.OutboxEventRepository;
import rs.sep.plugin.crypto.service.DepositRules.Decision;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Slf4j
@Service
public class SettlementService {

    private static final String METHOD = "CRYPTO";

    private final CryptoPaymentRepository payments;
    private final CryptoDepositRepository deposits;
    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String topic;

    public SettlementService(CryptoPaymentRepository payments, CryptoDepositRepository deposits,
                             OutboxEventRepository outbox, JsonMapper jsonMapper, Clock clock,
                             @Value("${sep.kafka.attempt-results-topic}") String topic) {
        this.payments = payments;
        this.deposits = deposits;
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.topic = topic;
    }

    @Transactional
    public void settle(String txHash, boolean succeeded) {
        CryptoPayment payment = lockPaymentOf(txHash);
        CryptoDeposit deposit = deposits.findById(txHash).orElseThrow();
        if (deposit.getStatus() != DepositStatus.SEEN) {
            return;
        }

        Instant now = now();
        Decision decision = DepositRules.decide(payment, deposit, succeeded, now);
        switch (decision) {
            case ACCEPT -> {
                deposit.setStatus(DepositStatus.ACCEPTED);
                payment.setTxHash(txHash);
                finish(payment, CryptoPaymentStatus.CONFIRMED, now);
            }
            case UNDERPAID -> {
                deposit.setStatus(DepositStatus.TO_RETURN);
                finish(payment, CryptoPaymentStatus.FAILED, now);
            }
            case RETURN -> deposit.setStatus(DepositStatus.TO_RETURN);
            case IGNORE -> deposit.setStatus(DepositStatus.IGNORED);
        }
        log.info("Deposit {} for attempt {}: {}", txHash, payment.getAttemptId(), decision);
    }

    @Transactional
    public void expire(UUID attemptId) {
        CryptoPayment payment = payments.findForUpdate(attemptId).orElseThrow();
        if (payment.getStatus() != CryptoPaymentStatus.AWAITING
                || deposits.existsByAttemptIdAndStatus(attemptId, DepositStatus.SEEN)) {
            return;
        }
        finish(payment, CryptoPaymentStatus.EXPIRED, now());
    }

    @Transactional
    public void drop(String txHash) {
        lockPaymentOf(txHash);
        CryptoDeposit deposit = deposits.findById(txHash).orElseThrow();
        if (deposit.getStatus() == DepositStatus.SEEN) {
            deposit.setStatus(DepositStatus.DROPPED);
            log.warn("Deposit {} is no longer on the chain", txHash);
        }
    }

    private CryptoPayment lockPaymentOf(String txHash) {
        UUID attemptId = deposits.findAttemptId(txHash).orElseThrow();
        return payments.findForUpdate(attemptId).orElseThrow();
    }

    private void finish(CryptoPayment payment, CryptoPaymentStatus status, Instant now) {
        payment.setStatus(status);
        UUID eventId = UUID.randomUUID();
        AttemptResultEvent event = new AttemptResultEvent(eventId, payment.getAttemptId(), METHOD,
                status.getPspStatus(), payment.getAmount(), payment.getCurrency(), payment.getTxHash(), now);
        outbox.insert(eventId, payment.getAttemptId(), OutboxEvent.ATTEMPT_RESULT, topic,
                jsonMapper.writeValueAsString(event), now);
        log.info("Attempt {} -> {}", payment.getAttemptId(), status);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
