package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.parking.model.Vehicle;

import java.util.List;
import java.util.UUID;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findAllByUserIdOrderByPlateNumber(UUID userId);
}
