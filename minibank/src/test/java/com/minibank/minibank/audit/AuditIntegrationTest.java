package com.minibank.minibank.audit;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.Currency;
import com.minibank.minibank.common.exception.InsufficientFundsException;
import com.minibank.minibank.transaction.TransactionRepository;
import com.minibank.minibank.transaction.TransactionService;
import com.minibank.minibank.transaction.TransferRequest;
import com.minibank.minibank.user.Role;
import com.minibank.minibank.user.User;
import com.minibank.minibank.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class AuditIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7");

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AuditEventRepository auditEventRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private User sourceUser;
    private User targetUser;
    private Account sourceAccount;
    private Account targetAccount;

    @BeforeEach
    void setUp() {
        // 1. Limpieza ordenada para evitar violaciones de Foreign Key y estado residual
        auditEventRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        sourceUser = userRepository.save(new User("source_user", "source@minibank.com", "password123", Role.USER));
        targetUser = userRepository.save(new User("target_user", "target@minibank.com", "password123", Role.USER));

        sourceAccount = accountRepository.save(new Account(sourceUser, Currency.USD, new BigDecimal("100.00")));
        targetAccount = accountRepository.save(new Account(targetUser, Currency.USD, new BigDecimal("50.00")));
    }

    @Test
    @WithMockUser(username = "audit@minibank.com", roles = {"USER"})
    @DisplayName("Debe persistir exactamente un evento de auditoría en MongoDB tras un commit exitoso en Postgres")
    void shouldPersistAuditEventAfterSuccessfulTransfer() {
        TransferRequest request = new TransferRequest(
                sourceAccount.getId(),
                targetAccount.getId(),
                new BigDecimal("30.00")
        );

        transactionService.transfer(request, null);

        // Verificación en MongoDB
        List<AuditEvent> events = auditEventRepository.findAll();
        assertThat(events).hasSize(1);

        AuditEvent event = events.get(0);
        assertThat(event.getEventType()).isEqualTo(AuditEventType.TRANSFER_COMPLETED);
        assertThat(event.getUserId()).isEqualTo(sourceUser.getId());
        assertThat(event.getFromAccountId()).isEqualTo(sourceAccount.getId());
        assertThat(event.getToAccountId()).isEqualTo(targetAccount.getId());
        assertThat(event.getAmount()).isEqualByComparingTo("30.00");
        assertThat(event.getCurrency()).isEqualTo("USD");
        assertThat(event.getTransactionId()).isNotNull();
        assertThat(event.getCreatedAt()).isNotNull();
        assertThat(event.getMetadata()).isNotNull();
    }

    @Test
    @WithMockUser(username = "audit@minibank.com", roles = {"USER"})
    @DisplayName("No debe persistir ningún evento en MongoDB si la transacción en Postgres hace rollback")
    void shouldNotPersistAuditEventWhenTransactionRollsBack() {
        TransferRequest request = new TransferRequest(
                sourceAccount.getId(),
                targetAccount.getId(),
                new BigDecimal("999.00") // Saldo insuficiente
        );

        assertThatThrownBy(() -> transactionService.transfer(request, null))
                .isInstanceOf(InsufficientFundsException.class);

        // Garantía transaccional: el evento AFTER_COMMIT no se disparó
        List<AuditEvent> events = auditEventRepository.findAll();
        assertThat(events).isEmpty();
    }
}