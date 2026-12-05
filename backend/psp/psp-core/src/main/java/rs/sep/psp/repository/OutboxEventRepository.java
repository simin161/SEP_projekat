package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.psp.model.OutboxEvent;

import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query(value = """
            select * from outbox_event
            where topic is not null and published_at is null
            order by created_at
            limit :limit
            for update skip locked""", nativeQuery = true)
    List<OutboxEvent> lockPendingKafkaEvents(@Param("limit") int limit);
}
