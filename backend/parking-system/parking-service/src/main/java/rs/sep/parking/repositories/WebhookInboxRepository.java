package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import rs.sep.parking.model.WebhookInbox;

import java.time.Instant;

public interface WebhookInboxRepository extends JpaRepository<WebhookInbox, String> {

    @Modifying
    @Query(value = """
            INSERT INTO webhook_inbox (event_id, type, psp_payment_id, received_at)
            VALUES (:eventId, :type, :paymentId, :receivedAt)
            ON conflict (event_id) do nothing""", nativeQuery = true)
    int insertIfAbsent(String eventId, String type, String paymentId, Instant receivedAt);

    @Modifying
    @Query("UPDATE WebhookInbox w SET w.processedAt = :processedAt WHERE w.eventId = :eventId")
    int markProcessed(String eventId, Instant processedAt);
}
