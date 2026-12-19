ALTER TABLE usuarios
    ADD COLUMN wallet_address VARCHAR(42) NULL,
    ADD COLUMN wallet_link_challenge VARCHAR(500) NULL,
    ADD COLUMN wallet_link_challenge_expires_at TIMESTAMP NULL;

CREATE UNIQUE INDEX uk_usuarios_wallet_address
    ON usuarios (wallet_address);