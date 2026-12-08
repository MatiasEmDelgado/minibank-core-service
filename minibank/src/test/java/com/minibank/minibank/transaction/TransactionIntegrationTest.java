package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.Currency;
import com.minibank.minibank.user.User;
import com.minibank.minibank.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;


import com.minibank.minibank.common.exception.InsufficientFundsException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;

import java.math.BigDecimal;
import java.util.UUID;

import static com.minibank.minibank.user.Role.USER;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class TransactionIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private UserRepository userRepository;

    private Account sourceAccount;
    private Account targetAccount;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        // 1. Usuario Emisor (Sender)
        String senderId = UUID.randomUUID().toString().substring(0, 8);
        User sender = new User();
        sender.setName("Sender User");
        sender.setEmail("sender_" + senderId + "@minibank.com");
        sender.setPasswordHash("hashpass");
        sender.setRole(USER);
        sender = userRepository.save(sender);

        // 2. Usuario Receptor (Receiver)
        String receiverId = UUID.randomUUID().toString().substring(0, 8);
        User receiver = new User();
        receiver.setName("Receiver User");
        receiver.setEmail("receiver_" + receiverId + "@minibank.com");
        receiver.setPasswordHash("hashpass");
        receiver.setRole(USER);
        receiver = userRepository.save(receiver);

        // 3. Una cuenta ARS para cada usuario (cumple con uk_accounts_user_currency)
        sourceAccount = accountRepository.save(new Account(sender, Currency.ARS, new BigDecimal("1000.00")));
        targetAccount = accountRepository.save(new Account(receiver, Currency.ARS, new BigDecimal("200.00")));
    }

    @Test
    @DisplayName("Idempotencia: dos llamadas con la misma clave deben procesar la transferencia una sola vez")
    void shouldProcessTransferOnlyOnceWhenSameIdempotencyKeyIsUsed() {
        // Arrange
        String idempotencyKey = "key-" + UUID.randomUUID();
        TransferRequest request = new TransferRequest(sourceAccount.getId(), targetAccount.getId(), new BigDecimal("300.00"));

        // Act
        // Primera llamada: debe transferir
        TransactionResponse firstResponse = transactionService.transfer(request, idempotencyKey);

        // Segunda llamada: debe detectar la clave y devolver la respuesta cacheada sin volver a debitar
        TransactionResponse secondResponse = transactionService.transfer(request, idempotencyKey);

        // Assert
        assertThat(firstResponse).isNotNull();
        assertThat(secondResponse).isNotNull();
        assertThat(firstResponse.id()).isEqualTo(secondResponse.id());

        // Verificamos los balances finales en la base de datos
        Account updatedSource = accountRepository.findById(sourceAccount.getId()).orElseThrow();
        Account updatedTarget = accountRepository.findById(targetAccount.getId()).orElseThrow();

        // Solo se tuvo que debitar 300 una sola vez: 1000 - 300 = 700
        assertThat(updatedSource.getBalance()).isEqualByComparingTo("700.00");
        // Solo se tuvo que acreditar 300 una sola vez: 200 + 300 = 500
        assertThat(updatedTarget.getBalance()).isEqualByComparingTo("500.00");

        // En la tabla transactions debe existir solo 1 registro
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrencia: dos transferencias simultáneas que superan el saldo deben serializarse por bloqueo pesimista")
    void shouldPreventRaceConditionUsingPessimisticLocking() throws Exception {
        // Arrange
        // La cuenta origen arranca con 1000 ARS.
        // Haremos 2 transferencias de 600 ARS concurrentes (total requerido: 1200 ARS).
        // Solo 1 debe tener éxito; la otra debe fallar por fondos insuficientes.
        BigDecimal transferAmount = new BigDecimal("600.00");
        TransferRequest request1 = new TransferRequest(sourceAccount.getId(), targetAccount.getId(), transferAmount);
        TransferRequest request2 = new TransferRequest(sourceAccount.getId(), targetAccount.getId(), transferAmount);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        // Act: Preparamos los 2 hilos concurrentes
        Future<?> future1 = executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await(); // Espera la señal de disparo conjunto
                return transactionService.transfer(request1, "concurrent-key-1");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        Future<?> future2 = executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await(); // Espera la señal de disparo conjunto
                return transactionService.transfer(request2, "concurrent-key-2");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Esperamos que ambos hilos estén listos en la línea de largada y damos la señal
        readyLatch.await();
        startLatch.countDown();

        int successCount = 0;
        int failureCount = 0;

        // Evaluamos el resultado del hilo 1
        try {
            future1.get();
            successCount++;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re && re.getCause() instanceof InsufficientFundsException) {
                failureCount++;
            }
        }

        // Evaluamos el resultado del hilo 2
        try {
            future2.get();
            successCount++;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re && re.getCause() instanceof InsufficientFundsException) {
                failureCount++;
            }
        }

        executor.shutdown();

        // Assert
        // Exactamente una debió pasar y la otra debió ser rechazada por saldo
        assertThat(successCount).isEqualTo(1);
        assertThat(failureCount).isEqualTo(1);

        // Verificamos el saldo final en la base de datos real
        Account updatedSource = accountRepository.findById(sourceAccount.getId()).orElseThrow();
        Account updatedTarget = accountRepository.findById(targetAccount.getId()).orElseThrow();

        // 1000 - 600 = 400
        assertThat(updatedSource.getBalance()).isEqualByComparingTo("400.00");
        // 200 + 600 = 800
        assertThat(updatedTarget.getBalance()).isEqualByComparingTo("800.00");

        // En la base de datos solo debe haberse persistido 1 transacción
        assertThat(transactionRepository.count()).isEqualTo(1);
    }
}