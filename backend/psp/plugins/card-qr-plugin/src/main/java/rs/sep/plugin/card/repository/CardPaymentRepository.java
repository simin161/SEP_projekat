package rs.sep.plugin.card.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import rs.sep.plugin.card.model.CardPayment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CardPaymentRepository extends JpaRepository<CardPayment, UUID> {

    /** Callback banke nosi MERCHANT_ID + STAN + PSP_TIMESTAMP, ne attemptId. */
    Optional<CardPayment> findByBankMerchantIdAndStanAndPspTimestamp(String bankMerchantId, long stan,
                                                                      Instant pspTimestamp);

    /** Sledeci STAN iz sekvence stan_seq. */
    @Query(value = "SELECT nextval('stan_seq')", nativeQuery = true)
    long nextStan();
}
