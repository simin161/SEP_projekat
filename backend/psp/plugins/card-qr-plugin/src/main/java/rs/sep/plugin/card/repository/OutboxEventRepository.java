package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.card.model.OutboxEvent;

import java.time.Instant;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Mora da se pozove u transakciji koja menja status pokusaja (PaymentResultService.apply):
     * ili se upisu oba, ili nijedno.
     */
    @Modifying
    @Query(value = """
            INSERT INTO outbox_event (id, aggregate_id, event_type, topic, payload, created_at)
            VALUES (:id, :aggregateId, :eventType, :topic, :payload, :createdAt)
            """, nativeQuery = true)
    int insert(@Param("id") UUID id,
               @Param("aggregateId") UUID aggregateId,
               @Param("eventType") String eventType,
               @Param("topic") String topic,
               @Param("payload") String payload,
               @Param("createdAt") Instant createdAt);
}
