-- Se ejecuta en cada arranque (R2dbcConfiguration). Es idempotente: no falla si la tabla ya existe.
CREATE TABLE IF NOT EXISTS products (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    code            VARCHAR(30)    NOT NULL,
    name            VARCHAR(100)   NOT NULL,
    brand           VARCHAR(100)   NOT NULL,
    category        VARCHAR(20)    NOT NULL,
    description     VARCHAR(255),
    price           DECIMAL(12, 2) NOT NULL,
    stock           INT            NOT NULL,
    created_at      TIMESTAMP      NOT NULL,
    updated_at      TIMESTAMP      NOT NULL,
    -- Bloqueo optimista: cada UPDATE exige la versión leída y la incrementa
    version         BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_products_code UNIQUE (code),
    CONSTRAINT ck_products_amounts CHECK (price > 0 AND stock >= 0)
);

-- Bases creadas con una versión anterior del esquema (p. ej. el volumen de Docker)
ALTER TABLE products ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0 NOT NULL;

-- Transactional Outbox: los eventos se guardan aquí en la misma transacción que el cambio del producto
-- y OutboxRelay los publica en Kafka (published_at queda NULL mientras estén pendientes).
CREATE TABLE IF NOT EXISTS product_outbox (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id     VARCHAR(36)   NOT NULL,
    aggregate_id BIGINT        NOT NULL,
    event_type   VARCHAR(20)   NOT NULL,
    payload      VARCHAR(4000) NOT NULL,
    created_at   TIMESTAMP     NOT NULL,
    published_at TIMESTAMP,
    CONSTRAINT uk_product_outbox_event UNIQUE (event_id)
);
CREATE INDEX IF NOT EXISTS ix_product_outbox_pending ON product_outbox (published_at, id);
