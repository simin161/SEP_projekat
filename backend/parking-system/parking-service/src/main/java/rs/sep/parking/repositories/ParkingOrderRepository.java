package rs.sep.parking.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import rs.sep.parking.model.ParkingOrder;

import java.util.Optional;
import java.util.UUID;

public interface ParkingOrderRepository extends JpaRepository<ParkingOrder, UUID> {

    Optional<ParkingOrder> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("update ParkingOrder o set o.pspPaymentId = :paymentId where o.id = :id and o.pspPaymentId is null")
    int attachPaymentId(UUID id, String paymentId);
}
