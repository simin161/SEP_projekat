package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.BankMerchant;

public interface BankMerchantRepository extends JpaRepository<BankMerchant, String> {
}