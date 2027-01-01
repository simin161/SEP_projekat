package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.plugin.crypto.model.CryptoPayment;

import java.util.Optional;
import java.util.UUID;

public interface CryptoPaymentRepository extends JpaRepository<CryptoPayment, UUID> {

    @EntityGraph(attributePaths = "wallet")
    Optional<CryptoPayment> findWithWalletByAttemptId(UUID attemptId);
}
