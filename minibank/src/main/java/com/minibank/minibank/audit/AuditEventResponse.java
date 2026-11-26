package com.minibank.minibank.audit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record AuditEventResponse(
        String id,
        AuditEventType eventType,
        Long userId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
        String currency,
        Long transactionId,
        Instant createdAt,
        Map<String, Object> metadata
) {
    public static AuditEventResponse fromEntity(AuditEvent entity) {
        return new AuditEventResponse(
                entity.getId(),
                entity.getEventType(),
                entity.getUserId(),
                entity.getFromAccountId(),
                entity.getToAccountId(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getTransactionId(),
                entity.getCreatedAt(),
                entity.getMetadata()
        );
    }
}