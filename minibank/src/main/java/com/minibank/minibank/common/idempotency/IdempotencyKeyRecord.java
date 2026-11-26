package com.minibank.minibank.common.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKeyRecord {

    @Id
    @Column(nullable = false, length = 255)
    private String key;

    @Column(name = "response_body", nullable = false, columnDefinition = "TEXT")
    private String responseBody;

    @Column(name = "status_code", nullable = false)
    private int statusCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public IdempotencyKeyRecord() {
    }

    public IdempotencyKeyRecord(String key, String responseBody, int statusCode) {
        this.key = key;
        this.responseBody = responseBody;
        this.statusCode = statusCode;
        this.createdAt = Instant.now();
    }

    public String getKey() { return key; }
    public String getResponseBody() { return responseBody; }
    public int getStatusCode() { return statusCode; }
    public Instant getCreatedAt() { return createdAt; }
}