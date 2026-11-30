package rs.sep.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.bank.model.BankAccount;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    Optional<BankAccount> findFirstByCustomerIdAndCurrency(UUID customerId, String currency);

    @Modifying
    @Query("""
            UPDATE BankAccount a
            SET a.available = a.available - :amount,
                a.reserved = a.reserved + :amount,
                a.version = a.version + 1
            WHERE a.id = :accountId
              AND a.available >= :amount
            """)
    int reserve(@Param("accountId") UUID accountId, @Param("amount") BigDecimal amount);
}