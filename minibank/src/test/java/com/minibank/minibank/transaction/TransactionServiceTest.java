package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.Currency;
import com.minibank.minibank.common.exception.BusinessRuleException;
import com.minibank.minibank.common.exception.InsufficientFundsException;
import com.minibank.minibank.common.idempotency.IdempotencyKeyRepository;
import com.minibank.minibank.user.Role;
import com.minibank.minibank.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private TransactionService transactionService;

    private User sender;
    private User receiver;
    private Account sourceAccount;
    private Account targetAccount;

    @BeforeEach
    void setUp() {
        // Dos usuarios reales y diferenciados para el flujo de transferencia
        sender = new User("Chavo", "chavo@vecindad.com", "pass", Role.USER);
        receiver = new User("Don Ramon", "monchito@vecindad.com", "pass", Role.USER);

        // Cuenta origen de ARS perteneciente al Chavo (saldo: 100.00)
        sourceAccount = new Account(sender, Currency.ARS, new BigDecimal("100.00"));

        // Cuenta destino de ARS perteneciente a Don Ramón (saldo: 50.00)
        targetAccount = new Account(receiver, Currency.ARS, new BigDecimal("50.00"));
    }

    @Test
    @DisplayName("Debe lanzar BusinessRuleException si cuenta origen y destino son iguales")
    void shouldThrowExceptionWhenTransferringToSameAccount() {
        // Arrange
        TransferRequest request = new TransferRequest(1L, 1L, new BigDecimal("50.00"));

        // Act & Assert
        assertThatThrownBy(() -> transactionService.transfer(request, "key-same-account"))
                .isInstanceOf(BusinessRuleException.class);

        // Verificación: la base de datos ni siquiera debió ser consultada
        verifyNoInteractions(accountRepository);
        verifyNoInteractions(transactionRepository);
    }

    @Test
    @DisplayName("Debe lanzar InsufficientFundsException cuando el saldo es insuficiente")
    void shouldThrowExceptionWhenInsufficientFunds() {
        // Arrange: la cuenta origen tiene 100, pero pide transferir 200
        TransferRequest request = new TransferRequest(1L, 2L, new BigDecimal("200.00"));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(targetAccount));

        // Act & Assert
        assertThatThrownBy(() -> transactionService.transfer(request, "key-insufficient"))
                .isInstanceOf(InsufficientFundsException.class);

        // Verificación: nunca debió persistirse una transacción
        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Debe lanzar BusinessRuleException si las cuentas tienen distinta moneda")
    void shouldThrowExceptionWhenCurrenciesDiffer() {
        // Arrange: destino en USD
        Account targetUsdAccount = new Account(receiver, Currency.USD, BigDecimal.ZERO);
        TransferRequest request = new TransferRequest(1L, 2L, new BigDecimal("50.00"));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(targetUsdAccount));

        // Act & Assert
        assertThatThrownBy(() -> transactionService.transfer(request, "key-currency-mismatch"))
                .isInstanceOf(BusinessRuleException.class);

        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Debe realizar la transferencia exitosamente cuando todos los datos son válidos")
    void shouldTransferSuccessfully() throws Exception {
        // Arrange
        TransferRequest request = new TransferRequest(1L, 2L, new BigDecimal("40.00"));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(targetAccount));

        // Simulamos que el save devuelve la misma entidad guardada
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Simulamos la serialización para la idempotencia
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"status\":\"mocked\"}");

        // Act
        TransactionResponse response = transactionService.transfer(request, "key-success");

        // Assert
        // 1. Verificamos el DTO de respuesta
        org.assertj.core.api.Assertions.assertThat(response).isNotNull();
        org.assertj.core.api.Assertions.assertThat(response.amount()).isEqualByComparingTo("40.00");

        // 2. Verificamos que los saldos cambiaron en los objetos en memoria
        // Origen tenía 100 - 40 = 60
        org.assertj.core.api.Assertions.assertThat(sourceAccount.getBalance()).isEqualByComparingTo("60.00");
        // Destino tenía 50 + 40 = 90
        org.assertj.core.api.Assertions.assertThat(targetAccount.getBalance()).isEqualByComparingTo("90.00");

        // 3. Verificamos que el repositorio sí guardó la transacción exactamente una vez
        verify(transactionRepository, times(1)).save(any(Transaction.class));
    }
}