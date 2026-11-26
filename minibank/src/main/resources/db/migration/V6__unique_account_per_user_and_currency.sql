ALTER TABLE accounts
    ADD CONSTRAINT uk_accounts_user_currency UNIQUE (user_id, currency);