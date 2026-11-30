package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.parking.model.ParkingOrder;

import java.util.UUID;

public interface ParkingOrderRepository extends JpaRepository<ParkingOrder, UUID> {
}
