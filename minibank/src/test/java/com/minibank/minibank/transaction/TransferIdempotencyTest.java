package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class TransferIdempotencyTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private UserService userService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    void repeatedClicks_withSameIdempotencyKey_executesOnlyOnce() throws Exception {
        // Arrange: Dos usuarios distintos para cumplir con uk_accounts_user_currency
        String senderEmail = "idem_sender_" + System.currentTimeMillis() + "@test.com";
        UserResponse sender = userService.createUser(new CreateUserRequest("Sender Idem", senderEmail));

        String receiverEmail = "idem_receiver_" + System.currentTimeMillis() + "@test.com";
        UserResponse receiver = userService.createUser(new CreateUserRequest("Receiver Idem", receiverEmail));

        // Cuenta origen para sender (USD) con 100 USD iniciales
        Account from = accountRepository.save(new Account(userService.getEntityById(sender.id()), Currency.USD, BigDecimal.ZERO));
        transactionService.deposit(from.getId(), new DepositRequest(new BigDecimal("100.00")));

        // Cuenta destino para receiver (USD) con 0 USD
        Account to = accountRepository.save(new Account(userService.getEntityById(receiver.id()), Currency.USD, BigDecimal.ZERO));

        // La misma clave de idempotencia compartida para las 20 peticiones
        String sharedKey = UUID.randomUUID().toString();
        int attempts = 20;
        BigDecimal transferAmount = new BigDecimal("50.00");

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();

        // Act: 20 peticiones al mismo tiempo con la MISMA clave
        for (int i = 0; i < attempts; i++) {
            pool.submit(() -> {
                try {
                    ready.countDown();
                    go.await();

                    TransactionResponse res = transactionService.transfer(
                            new TransferRequest(from.getId(), to.getId(), transferAmount),
                            sharedKey
                    );
                    if (res != null) {
                        ok.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        ready.await();
        go.countDown();
        pool.shutdown();
        pool.awaitTermination(10, TimeUnit.SECONDS);

        // Assert:
        Account finalFrom = accountRepository.findById(from.getId()).orElseThrow();
        Account finalTo = accountRepository.findById(to.getId()).orElseThrow();

        System.out.println("==========================================");
        System.out.println("Intentos con éxito recibidos: " + ok.get());
        System.out.println("Saldo final ORIGEN: " + finalFrom.getBalance());
        System.out.println("Saldo final DESTINO: " + finalTo.getBalance());
        System.out.println("==========================================");

        // 1. A pesar de los 20 intentos, el saldo de origen solo debe haberse debitado UNA vez (100 - 50 = 50)
        assertEquals(0, new BigDecimal("50.00").compareTo(finalFrom.getBalance()),
                "El saldo de origen se debitó más de una vez");

        // 2. El destino solo debe haber recibido 50
        assertEquals(0, new BigDecimal("50.00").compareTo(finalTo.getBalance()),
                "El saldo de destino recibió más de una acreditación");

        // 3. En la tabla transactions debe existir exactamente 1 registro de transferencia
        List<Transaction> txs = transactionRepository.findByAccountId(from.getId());
        long transferTxCount = txs.stream().filter(t -> t.getType() == TransactionType.TRANSFER).count();
        assertEquals(1, transferTxCount, "Se crearon múltiples filas en transactions para la misma intención");
    }
}