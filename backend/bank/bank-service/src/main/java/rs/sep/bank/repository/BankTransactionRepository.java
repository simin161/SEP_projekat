package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.sep.bank.model.BankTransaction;

import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
}