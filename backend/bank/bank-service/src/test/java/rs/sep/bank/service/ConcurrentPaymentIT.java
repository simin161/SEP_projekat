package rs.sep.bank.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.BankCustomer;
import rs.sep.bank.repository.BankAccountRepository;
import rs.sep.bank.repository.BankCustomerRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
class ConcurrentPaymentIT {

    @Autowired
    BankCustomerRepository customers;
    @Autowired
    BankAccountRepository accounts;
    @Autowired
    TransactionTemplate transaction;

    BankCustomer customer;
    BankAccount account;

    // pre svakog testa: nov kupac i racun sa 100 RSD
    @BeforeEach
    void setUp() {
        customer = customers.save(BankCustomer.builder()
                .username("test-ss8").passwordHash("x").fullName("Test SS8").build());
        account = accounts.save(BankAccount.builder()
                .customer(customer).accountNumber("999000000000000008").currency("RSD")
                .available(new BigDecimal("100.00")).build());
    }

    // posle svakog testa: obrisi ih, da baza ostane kakva je bila
    @AfterEach
    void cleanUp() {
        accounts.deleteById(account.getId());
        customers.deleteById(customer.getId());
    }

    // pusti vise placanja u istom trenutku i vrati koliko ih je proslo
    private int payAtTheSameTime(int count, String amount) throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            results.add(threads.submit(() -> {
                start.await(); // cekaj na startu
                return transaction.execute(status ->
                        accounts.reserve(account.getId(), new BigDecimal(amount)));
            }));
        }
        start.countDown(); // svi krecu

        int succeeded = 0;
        for (Future<Integer> result : results) {
            succeeded += result.get(); // reserve vraca 1 (proslo) ili 0 (odbijeno)
        }
        threads.shutdown();
        return succeeded;
    }

    @Test
    void onlyOnePaymentPassesWhenThereIsMoneyForOne() throws Exception {
        int succeeded = payAtTheSameTime(10, "80.00");

        assertThat(succeeded).isEqualTo(1);
        BankAccount after = accounts.findById(account.getId()).orElseThrow();
        assertThat(after.getAvailable()).isEqualByComparingTo("20.00");
        assertThat(after.getReserved()).isEqualByComparingTo("80.00");
    }

    @Test
    void allPaymentsPassWhenThereIsMoneyForAll() throws Exception {
        int succeeded = payAtTheSameTime(10, "10.00");

        assertThat(succeeded).isEqualTo(10);
        BankAccount after = accounts.findById(account.getId()).orElseThrow();
        assertThat(after.getAvailable()).isEqualByComparingTo("0.00");
        assertThat(after.getReserved()).isEqualByComparingTo("100.00");
    }
}