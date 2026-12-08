package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.AccountService;
import com.minibank.minibank.account.Currency;
import com.minibank.minibank.user.CreateUserRequest;
import com.minibank.minibank.user.UserResponse;
import com.minibank.minibank.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class TransferConcurrencyTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private UserService userService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    void concurrentTransfers_keepBalancesConsistent() throws Exception {
        // Arrange: Crear dos usuarios distintos para respetar la restricción uk_accounts_user_currency
        String senderEmail = "sender_" + System.currentTimeMillis() + "@test.com";
        UserResponse senderUser = userService.createUser(new CreateUserRequest("Sender Concurrency", senderEmail));

        String receiverEmail = "receiver_" + System.currentTimeMillis() + "@test.com";
        UserResponse receiverUser = userService.createUser(new CreateUserRequest("Receiver Concurrency", receiverEmail));

        // Cuenta origen para sender (USD) con 100.00 USD de saldo
        Account fromAccount = accountRepository.save(new Account(
                userService.getEntityById(senderUser.id()),
                Currency.USD,
                BigDecimal.ZERO
        ));
        transactionService.deposit(fromAccount.getId(), new DepositRequest(new BigDecimal("100.00")));

        // Cuenta destino para receiver (USD) con 0.00 USD
        Account toAccount = accountRepository.save(new Account(
                userService.getEntityById(receiverUser.id()),
                Currency.USD,
                BigDecimal.ZERO
        ));

        // Act: 10 hilos disparando transferencias de 10.00 USD al mismo instante
        int threads = 10;
        BigDecimal transferAmount = new BigDecimal("10.00");
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);

        AtomicInteger ok = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    ready.countDown();
                    go.await();

                    transactionService.transfer(new TransferRequest(
                            fromAccount.getId(),
                            toAccount.getId(),
                            transferAmount
                    ));
                    ok.incrementAndGet();
                } catch (Exception e) {
                    failed.incrementAndGet();
                }
            });
        }

        ready.await();
        go.countDown();

        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        // Assert
        Account finalFrom = accountRepository.findById(fromAccount.getId()).orElseThrow();
        Account finalTo = accountRepository.findById(toAccount.getId()).orElseThrow();

        System.out.println("==========================================");
        System.out.println("Transferencias exitosas: " + ok.get());
        System.out.println("Transferencias fallidas: " + failed.get());
        System.out.println("Saldo final ORIGEN: " + finalFrom.getBalance());
        System.out.println("Saldo final DESTINO: " + finalTo.getBalance());
        System.out.println("==========================================");

        // Invariante 1: saldo_origen == 100 - (10 * ok)
        BigDecimal expectedFrom = new BigDecimal("100.00").subtract(transferAmount.multiply(BigDecimal.valueOf(ok.get())));
        assertEquals(0, expectedFrom.compareTo(finalFrom.getBalance()),
                "Invariante 1 rota: El saldo de origen no coincide con las transferencias exitosas");

        // Invariante 2: saldo_destino == 10 * ok
        BigDecimal expectedTo = transferAmount.multiply(BigDecimal.valueOf(ok.get()));
        assertEquals(0, expectedTo.compareTo(finalTo.getBalance()),
                "Invariante 2 rota: El saldo de destino no coincide con las transferencias exitosas");

        // Invariante 3: Conciliación con la tabla transactions
        List<Transaction> transactions = transactionRepository.findByAccountId(fromAccount.getId());
        long transferCount = transactions.stream()
                .filter(t -> t.getType() == TransactionType.TRANSFER)
                .count();
        assertEquals(ok.get(), transferCount,
                "Invariante 3 rota: La cantidad de filas en transactions no coincide con los éxitos");
    }
}