package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import rs.sep.parking.model.ParkingSession;

import java.time.Instant;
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
}
