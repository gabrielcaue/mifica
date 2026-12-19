CREATE TABLE usuario_wallets (
    id BIGINT NOT NULL AUTO_INCREMENT,
    usuario_id BIGINT NOT NULL,
    wallet_address VARCHAR(42) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_usuario_wallets_address UNIQUE (wallet_address),
    CONSTRAINT fk_usuario_wallets_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
);

CREATE INDEX idx_usuario_wallets_usuario ON usuario_wallets (usuario_id);

INSERT INTO usuario_wallets (usuario_id, wallet_address, created_at)
SELECT id, LOWER(wallet_address), CURRENT_TIMESTAMP
FROM usuarios
WHERE wallet_address IS NOT NULL AND TRIM(wallet_address) <> '';