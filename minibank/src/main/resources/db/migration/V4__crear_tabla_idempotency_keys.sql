CREATE TABLE idempotency_keys (
    key VARCHAR(255) PRIMARY KEY,
    response_body TEXT NOT NULL,
    status_code INT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Índice opcional para limpiezas periódicas por fecha
CREATE INDEX idx_idempotency_keys_created_at ON idempotency_keys (created_at);