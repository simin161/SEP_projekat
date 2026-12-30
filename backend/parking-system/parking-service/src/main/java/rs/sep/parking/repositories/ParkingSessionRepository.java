package rs.sep.parking.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import rs.sep.parking.model.ParkingSession;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParkingSessionRepository extends JpaRepository<ParkingSession, UUID> {

    @Query("""
        SELECT count(s) > 0
        FROM ParkingSession s
        WHERE s.vehicle.id = :vehicleId
        AND s.status = rs.sep.parking.model.enums.SessionStatus.ACTIVE
        AND s.endAt > :now
""")
    boolean existsActiveForVehicle(UUID vehicleId, Instant now);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    @Query("""
        SELECT s
        FROM ParkingSession s
        WHERE s.userId = :userId
        AND s.status = rs.sep.parking.model.enums.SessionStatus.ACTIVE
        AND s.endAt > :now
        ORDER BY s.endAt
""")
    List<ParkingSession> findActive(UUID userId, Instant now);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    Page<ParkingSession> findAllByUserIdOrderByStartAtDesc(UUID userId, Pageable pageable);

    Optional<ParkingSession> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ParkingSession s WHERE s.id = :id AND s.userId = :userId")
    Optional<ParkingSession> findByIdAndUserIdForUpdate(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ParkingSession s WHERE s.id = :id")
    Optional<ParkingSession> findByIdForUpdate(UUID id);
}
