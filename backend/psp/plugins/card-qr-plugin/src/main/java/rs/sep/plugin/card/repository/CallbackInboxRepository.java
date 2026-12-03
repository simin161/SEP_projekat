package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.plugin.card.model.CallbackInbox;
import rs.sep.plugin.card.model.CardPaymentStatus;

import java.util.UUID;

public interface CallbackInboxRepository extends JpaRepository<CallbackInbox, Long> {

    boolean existsByAttemptIdAndStatus(UUID attemptId, CardPaymentStatus status);
}
