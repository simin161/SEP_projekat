package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.psp.model.WebhookDelivery;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, UUID> {

    @Query("""
            select distinct d.merchant.id from WebhookDelivery d
            where d.status = rs.sep.psp.model.enums.WebhookDeliveryStatus.PENDING and d.nextAttemptAt <= :now""")
    List<UUID> findMerchantsWithDue(@Param("now") Instant now);

    @Transactional
    @Query(value = """
            update webhook_delivery set next_attempt_at = :leaseUntil
            where id in (select id from webhook_delivery
                         where merchant_id = :merchantId and status = 'PENDING' and next_attempt_at <= :now
                         order by next_attempt_at
                         limit :limit
                         for update skip locked)
            returning id""", nativeQuery = true)
    List<UUID> claimDue(@Param("merchantId") UUID merchantId, @Param("now") Instant now,
                        @Param("leaseUntil") Instant leaseUntil, @Param("limit") int limit);

    @Query("select d from WebhookDelivery d join fetch d.event join fetch d.merchant where d.id = :id")
    Optional<WebhookDelivery> findWithEventAndMerchant(@Param("id") UUID id);
}
