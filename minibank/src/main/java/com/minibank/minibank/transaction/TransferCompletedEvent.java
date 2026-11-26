package com.minibank.minibank.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record TransferCompletedEvent(
        Long transactionId,
        Long userId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
        String currency,
        Instant occurredAt,
        Map<String, Object> metadata
) {}