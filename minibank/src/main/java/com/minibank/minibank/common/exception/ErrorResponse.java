package com.minibank.minibank.common.exception;

import com.minibank.minibank.common.observability.CorrelationIdFilter;
import org.slf4j.MDC;

import java.time.Instant;
import java.util.Map;

public record ErrorResponse(
        int status,
        String error,
        String message,
        Instant timestamp,
        String correlationId,
        Map<String, String> validationErrors
) {
    public ErrorResponse(int status, String error, String message) {
        this(
                status,
                error,
                message,
                Instant.now(),
                MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY),
                null
        );
    }

    public ErrorResponse(int status, String error, String message, Map<String, String> validationErrors) {
        this(
                status,
                error,
                message,
                Instant.now(),
                MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY),
                validationErrors
        );
    }
}