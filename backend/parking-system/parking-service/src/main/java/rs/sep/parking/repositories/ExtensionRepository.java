package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.enums.ExtensionStatus;

import java.util.Optional;
import java.util.UUID;

public interface ExtensionRepository extends JpaRepository<Extension, UUID> {

    /** At most one row for PENDING: the unique index uq_extension_session_pending guarantees it. */
    Optional<Extension> findBySessionIdAndStatus(UUID sessionId, ExtensionStatus status);

    Optional<Extension> findByOrderId(UUID orderId);
}
