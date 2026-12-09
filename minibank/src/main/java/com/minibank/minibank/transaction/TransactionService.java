package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.AccountService;
import com.minibank.minibank.common.exception.AccountNotFoundException;
import com.minibank.minibank.common.exception.BusinessRuleException;
import com.minibank.minibank.common.exception.InsufficientFundsException;
import com.minibank.minibank.common.idempotency.IdempotencyKeyRecord;
import com.minibank.minibank.common.idempotency.IdempotencyKeyRepository;
import com.minibank.minibank.common.security.SecurityUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountService accountService;
    private final AccountRepository accountRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final ObjectMapper objectMapper;

    //para publicar los eventos de la auditoria y guardarlos en mongo
    private final ApplicationEventPublisher eventPublisher;

    public TransactionService(
            TransactionRepository transactionRepository,
            AccountService accountService,
            AccountRepository accountRepository,
            IdempotencyKeyRepository idempotencyKeyRepository,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher
    ) {
        this.transactionRepository = transactionRepository;
        this.accountService = accountService;
        this.accountRepository = accountRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.objectMapper = objectMapper;
        this.eventPublisher= eventPublisher;
    }

    @Transactional
    public TransactionResponse deposit(Long accountId, DepositRequest request) {

        //Account account = accountService.getEntityById(accountId);

        Account account = accountRepository.findByIdForUpdate(accountId).orElseThrow(() -> new AccountNotFoundException(accountId));;

        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isAdmin = SecurityUtils.hasRole("ADMIN");
        if (!isAdmin && currentUserId != null && !account.getUser().getId().equals(currentUserId)) {
            throw new AccountNotFoundException(accountId);
        }

        // Operaciones aritméticas seguras con BigDecimal
        account.setBalance(account.getBalance().add(request.amount()));

        Transaction tx = new Transaction(
                TransactionType.DEPOSIT,
                null,
                account,
                request.amount(),
                account.getCurrency()
        );

        Transaction savedTx = transactionRepository.save(tx);
        return TransactionResponse.fromEntity(savedTx);
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest request, String idempotencyKey) {
        // 1. Verificación rápida de idempotencia en caché
        TransactionResponse cachedResponse = getCachedIdempotentResponse(idempotencyKey);
        if (cachedResponse != null) {
            return cachedResponse;
        }

        // 2. Validación de regla básica: no transferir a la misma cuenta
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new BusinessRuleException("Source and destination accounts must be different");
        }

        // 3. Adquisición de locks pesimistas en orden ascendente (previene deadlocks)
        Long firstId = Math.min(request.fromAccountId(), request.toAccountId());
        Long secondId = Math.max(request.fromAccountId(), request.toAccountId());

        Account firstLocked = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new AccountNotFoundException(firstId));
        Account secondLocked = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new AccountNotFoundException(secondId));

        // Asignación directa de las referencias ya bloqueadas sin volver a consultar
        Account from = request.fromAccountId().equals(firstId) ? firstLocked : secondLocked;
        Account to = request.toAccountId().equals(firstId) ? firstLocked : secondLocked;

        // 4. Regla IDOR: Nadie puede transferir desde una cuenta ajena (salvo ADMIN)
        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isAdmin = SecurityUtils.hasRole("ADMIN");
        if (!isAdmin && currentUserId != null && !from.getUser().getId().equals(currentUserId)) {
            throw new AccountNotFoundException(request.fromAccountId());
        }

        // 5. Doble verificación (Double-Check) de idempotencia tras adquirir los locks
        cachedResponse = getCachedIdempotentResponse(idempotencyKey);
        if (cachedResponse != null) {
            return cachedResponse;
        }

        // 6. Validación de monedas
        if (from.getCurrency() != to.getCurrency()) {
            throw new BusinessRuleException("Cross-currency transfers are not supported yet");
        }

        // 7. Validación de saldo
        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw new InsufficientFundsException("Insufficient balance to perform transfer");
        }

        // 8. Actualización contable de saldos
        from.setBalance(from.getBalance().subtract(request.amount()));
        to.setBalance(to.getBalance().add(request.amount()));

        // 9. Registro de la transacción
        Transaction tx = new Transaction(
                TransactionType.TRANSFER,
                from,
                to,
                request.amount(),
                from.getCurrency()
        );
        Transaction savedTx = transactionRepository.save(tx);
        TransactionResponse response = TransactionResponse.fromEntity(savedTx);

        // 10. Persistir la respuesta de idempotencia si se envió clave
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            try {
                String responseJson = objectMapper.writeValueAsString(response);
                idempotencyKeyRepository.saveAndFlush(new IdempotencyKeyRecord(idempotencyKey, responseJson, 201));
            } catch (Exception e) {
                throw new IllegalStateException("Error saving idempotency key", e);
            }
        }

        // Publica el evento para guardar datos de auditoria en mongo
        eventPublisher.publishEvent(new TransferCompletedEvent(
                savedTx.getId(),
                from.getUser().getId(),
                from.getId(),
                to.getId(),
                request.amount(),
                from.getCurrency().name(),
                Instant.now(),
                Map.of("channel", "WEB_API", "idempotencyKey", idempotencyKey != null ? idempotencyKey : "NONE")
        ));

        return response;
    }

    private TransactionResponse getCachedIdempotentResponse(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        return idempotencyKeyRepository.findById(idempotencyKey)
                .map(record -> {
                    try {
                        return objectMapper.readValue(record.getResponseBody(), TransactionResponse.class);
                    } catch (Exception e) {
                        throw new IllegalStateException("Error parsing cached idempotency response", e);
                    }
                })
                .orElse(null);
    }

    @Transactional
    @Deprecated
    public TransactionResponse transferDeprecated(TransferRequest request, String idempotencyKey) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            // 1. Verificar si ya fue procesada con éxito previamente
            Optional<IdempotencyKeyRecord> existingKey = idempotencyKeyRepository.findById(idempotencyKey);
            if (existingKey.isPresent()) {
                try {
                    return objectMapper.readValue(existingKey.get().getResponseBody(), TransactionResponse.class);
                } catch (Exception e) {
                    throw new IllegalStateException("Error parsing cached idempotency response", e);
                }
            }
        }

        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new BusinessRuleException("Source and destination accounts must be different");
        }

        // Ordenar el bloqueo por ID ascendente para prevenir deadlocks
        Long firstId = Math.min(request.fromAccountId(), request.toAccountId());
        Long secondId = Math.max(request.fromAccountId(), request.toAccountId());

        accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new AccountNotFoundException(firstId));
        accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new AccountNotFoundException(secondId));

        // Obtener las referencias ya bloqueadas
        Account from = accountService.getEntityById(request.fromAccountId());
        Account to = accountService.getEntityById(request.toAccountId());

        // 2. Doble verificación (Double-Check):
        // Una vez que obtuvimos el lock de las cuentas, si otro hilo que tenía la misma clave
        // terminó antes de que nosotros adquiriéramos el lock, la clave ya estará persistida.
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<IdempotencyKeyRecord> doubleCheck = idempotencyKeyRepository.findById(idempotencyKey);
            if (doubleCheck.isPresent()) {
                try {
                    return objectMapper.readValue(doubleCheck.get().getResponseBody(), TransactionResponse.class);
                } catch (Exception e) {
                    throw new IllegalStateException("Error parsing cached idempotency response", e);
                }
            }
        }

        if (from.getCurrency() != to.getCurrency()) {
            throw new BusinessRuleException("Cross-currency transfers are not supported yet");
        }

        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw new InsufficientFundsException("Insufficient balance to perform transfer");
        }

        from.setBalance(from.getBalance().subtract(request.amount()));
        to.setBalance(to.getBalance().add(request.amount()));

        Transaction tx = new Transaction(
                TransactionType.TRANSFER,
                from,
                to,
                request.amount(),
                from.getCurrency()
        );

        Transaction savedTx = transactionRepository.save(tx);
        TransactionResponse response = TransactionResponse.fromEntity(savedTx);

        // Guardar la respuesta asociada a la clave
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            try {
                String responseJson = objectMapper.writeValueAsString(response);
                idempotencyKeyRepository.saveAndFlush(new IdempotencyKeyRecord(idempotencyKey, responseJson, 201));
            } catch (Exception e) {
                throw new IllegalStateException("Error saving idempotency key", e);
            }
        }

        return response;
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest request) {
        return transfer(request, null);
    }

    //OJO ACA; INTERESANTE DE VER 0_0
    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactionsByAccount(Long accountId) {
        accountService.getEntityById(accountId); // Valida existencia (404 si no está)
        return transactionRepository.findByAccountId(accountId)
                .stream()
                .map(TransactionResponse::fromEntity)
                .toList();
    }
}