package rs.sep.parking.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import rs.sep.parking.model.ParkingOrder;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParkingOrderRepository extends JpaRepository<ParkingOrder, UUID> {

    Optional<ParkingOrder> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByVehicleId(UUID vehicleId);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    Optional<ParkingOrder> findByPspPaymentIdAndUserId(String pspPaymentId, UUID userId);

    @EntityGraph(attributePaths = {"zone", "vehicle"})
    Page<ParkingOrder> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    List<ParkingOrder> findAllBySessionIdInOrderByCreatedAtAsc(Collection<UUID> sessionIds);

    @Modifying
    @Query("update ParkingOrder o set o.pspPaymentId = :paymentId where o.id = :id and o.pspPaymentId is null")
    int attachPaymentId(UUID id, String paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM ParkingOrder o WHERE o.merchantOrderId = :merchantOrderId")
    Optional<ParkingOrder> findLockedByMerchantOrderId(String merchantOrderId);
}
