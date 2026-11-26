package com.minibank.minibank.transaction;

import com.minibank.minibank.account.Currency;
import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
        Long id,
        TransactionType type,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
        Currency currency,
        Instant createdAt
) {
    public static TransactionResponse fromEntity(Transaction tx) {
        return new TransactionResponse(
                tx.getId(),
                tx.getType(),
                tx.getFromAccount() != null ? tx.getFromAccount().getId() : null,
                tx.getToAccount().getId(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getCreatedAt()
        );
    }
}