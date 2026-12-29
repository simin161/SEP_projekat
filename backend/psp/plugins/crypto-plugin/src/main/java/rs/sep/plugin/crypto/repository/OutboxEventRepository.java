package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.plugin.crypto.model.OutboxEvent;

import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}
