CREATE TABLE transactions (
                              id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                              type VARCHAR(20) NOT NULL,
                              from_account_id BIGINT,
                              to_account_id BIGINT NOT NULL,
                              amount NUMERIC(19, 2) NOT NULL,
                              currency VARCHAR(3) NOT NULL,
                              created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                              CONSTRAINT fk_tx_from_account FOREIGN KEY (from_account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
                              CONSTRAINT fk_tx_to_account FOREIGN KEY (to_account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
                              CONSTRAINT chk_tx_type CHECK (type IN ('DEPOSIT', 'TRANSFER')),
                              CONSTRAINT chk_tx_amount CHECK (amount > 0),
                              CONSTRAINT chk_tx_currency CHECK (currency IN ('ARS', 'USD'))
);

-- Índices indispensables para listar el historial de una cuenta eficientemente
CREATE INDEX idx_tx_to_account_id ON transactions (to_account_id);
CREATE INDEX idx_tx_from_account_id ON transactions (from_account_id);