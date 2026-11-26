package com.minibank.minibank.auth;

import com.minibank.minibank.account.Account;
import com.minibank.minibank.account.AccountRepository;
import com.minibank.minibank.account.Currency;
import com.minibank.minibank.common.exception.EmailAlreadyExistsException;
import com.minibank.minibank.common.exception.InvalidCredentialsException;
import com.minibank.minibank.common.security.JwtService;
import com.minibank.minibank.user.Role;
import com.minibank.minibank.user.User;
import com.minibank.minibank.user.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    private final AccountRepository accountRepository;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService, AccountRepository accountRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.findByEmail(request.email()).isPresent()) {
            throw new EmailAlreadyExistsException(request.email());
        }

        String hashedPassword = passwordEncoder.encode(request.password());
        User user = new User(request.name(), request.email(), hashedPassword, Role.USER);
        User savedUser = userRepository.save(user);

        // Creación automática de cuentas por defecto (ARS y USD con saldo 0)
        Account arsAccount = new Account(savedUser, Currency.ARS, BigDecimal.ZERO);
        Account usdAccount = new Account(savedUser, Currency.USD, BigDecimal.ZERO);
        accountRepository.save(arsAccount);
        accountRepository.save(usdAccount);

        String token = jwtService.generateToken(savedUser);
        return new AuthResponse(token, 30);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        // Mensaje genérico para evitar user enumeration (si no existe el email o falla el password, la respuesta es idéntica)
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        String token = jwtService.generateToken(user);
        return new AuthResponse(token, 30);
    }
}