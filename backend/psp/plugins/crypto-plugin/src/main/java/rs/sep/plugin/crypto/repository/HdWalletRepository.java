package rs.sep.plugin.crypto.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.plugin.crypto.model.HdWallet;

import java.util.UUID;

public interface HdWalletRepository extends JpaRepository<HdWallet, UUID> {
}
