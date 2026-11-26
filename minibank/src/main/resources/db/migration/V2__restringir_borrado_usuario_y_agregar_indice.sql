-- 1. Eliminar la foreign key previa con CASCADE
ALTER TABLE accounts DROP CONSTRAINT fk_accounts_user;

-- 2. Volver a crearla con RESTRICT
ALTER TABLE accounts
    ADD CONSTRAINT fk_accounts_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT;

-- 3. Crear el índice faltante sobre user_id
CREATE INDEX idx_accounts_user_id ON accounts (user_id);