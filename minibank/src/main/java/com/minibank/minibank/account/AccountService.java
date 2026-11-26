package com.minibank.minibank.account;

import com.minibank.minibank.common.exception.AccountNotFoundException;
import com.minibank.minibank.common.exception.UserNotFoundException;
import com.minibank.minibank.common.security.SecurityUtils;
import com.minibank.minibank.user.User;
import com.minibank.minibank.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final UserService userService;

    public AccountService(AccountRepository accountRepository, UserService userService) {
        this.accountRepository = accountRepository;
        this.userService = userService;
    }

    @Transactional
    public AccountResponse createAccount(Long userId, CreateAccountRequest request) {
        User user = userService.getEntityById(userId);
        Account account = new Account(user, request.currency(), BigDecimal.ZERO);
        Account savedAccount = accountRepository.save(account);
        return AccountResponse.fromEntity(savedAccount);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAccountsByUserId(Long userId) {

        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isAdmin = SecurityUtils.hasRole("ADMIN");
        // Si no es admin y quiere ver cuentas de otro usuario, lanzamos 404 para no filtrar existencia
        if (!isAdmin && currentUserId != null && !currentUserId.equals(userId)) {
            throw new UserNotFoundException(userId);
        }

        // Verificamos que el usuario exista; si no, lanza 404
        userService.getUserById(userId);
        return accountRepository.findByUserId(userId)
                .stream()
                .map(AccountResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountById(Long accountId) {
        Account account = getEntityById(accountId);
        return AccountResponse.fromEntity(account);
    }

    @Transactional(readOnly = true)
    public Account getEntityById(Long accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
    }
}