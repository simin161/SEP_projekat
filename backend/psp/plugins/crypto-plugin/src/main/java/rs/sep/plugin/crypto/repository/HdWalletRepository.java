package rs.sep.plugin.crypto.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.plugin.crypto.model.HdWallet;

import java.util.Optional;
import java.util.UUID;

public interface HdWalletRepository extends JpaRepository<HdWallet, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO hd_wallet (id, network, xpub)
            VALUES (:id, :network, :xpub)
            ON CONFLICT (network, xpub) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("network") String network, @Param("xpub") String xpub);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM HdWallet w WHERE w.network = :network AND w.xpub = :xpub")
    Optional<HdWallet> findForUpdate(@Param("network") String network, @Param("xpub") String xpub);
}
