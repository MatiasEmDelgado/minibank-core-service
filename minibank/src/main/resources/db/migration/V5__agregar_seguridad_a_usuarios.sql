-- Agregamos password_hash y role a la tabla users
-- Usamos un valor por defecto temporal para los registros existentes si los hubiera
ALTER TABLE users
    ADD COLUMN password_hash VARCHAR(255) NOT NULL DEFAULT '$2a$10$abcdefghijklmnopqrstuvwxyz1234567890abcdefghijklmnopqr',
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER';

-- Quitamos el valor por defecto de password_hash para que las futuras inserciones sean obligatorias
ALTER TABLE users ALTER COLUMN password_hash DROP DEFAULT;

-- Constraint de validación para los roles permitidos
ALTER TABLE users ADD CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'));