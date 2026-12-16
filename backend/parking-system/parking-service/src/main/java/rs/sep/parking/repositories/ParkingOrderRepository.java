package rs.sep.parking.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.parking.model.ParkingOrder;

import java.time.Instant;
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

    /**
     * ReconciliationJob: orders still waiting for the payment result, made before {@code createdBefore} and due
     * for a check. SKIP LOCKED: two instances of the service do not take the same rows.
     */
    @Query(value = """
            SELECT id FROM parking_order
            WHERE status = 'PENDING_PAYMENT'
              AND created_at <= :createdBefore
              AND (psp_next_check_at IS NULL OR psp_next_check_at <= :now)
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockDuePspChecks(@Param("createdBefore") Instant createdBefore, @Param("now") Instant now,
                                @Param("limit") int limit);

    @Modifying
    @Query("update ParkingOrder o set o.pspNextCheckAt = :nextCheckAt where o.id in :ids")
    int postponePspChecks(@Param("ids") Collection<UUID> ids, @Param("nextCheckAt") Instant nextCheckAt);

    /**
     * RefundJob: porudzbine koje cekaju povracaj i kojima je doslo vreme za (novi) pokusaj. SKIP LOCKED:
     * dve instance servisa ne uzimaju iste redove.
     */
    @Query(value = """
            SELECT id FROM parking_order
            WHERE status = 'REFUND_REQUIRED'
              AND (refund_next_attempt_at IS NULL OR refund_next_attempt_at <= :now)
            ORDER BY updated_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockDueRefunds(@Param("now") Instant now, @Param("limit") int limit);

    /** Uzete porudzbine se "zakupe" do {@code until}, da ih niko drugi ne uzme dok traje poziv PSP-u. */
    @Modifying
    @Query("update ParkingOrder o set o.refundNextAttemptAt = :until where o.id in :ids")
    int leaseRefunds(@Param("ids") Collection<UUID> ids, @Param("until") Instant until);
}
