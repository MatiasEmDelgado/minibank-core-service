package com.minibank.minibank.account;

import java.math.BigDecimal;
import java.time.Instant;

public record AccountResponse(
        Long id,
        Long userId,
        Currency currency,
        BigDecimal balance,
        Instant createdAt
) {
    public static AccountResponse fromEntity(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getUser().getId(),
                account.getCurrency(),
                account.getBalance(),
                account.getCreatedAt()
        );
    }
}