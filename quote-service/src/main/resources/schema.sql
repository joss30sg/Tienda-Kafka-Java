-- Catálogo local: proyección de los eventos de product-service (se actualiza solo con versiones más nuevas)
CREATE TABLE IF NOT EXISTS catalog_products (
    product_id BIGINT         PRIMARY KEY,
    code       VARCHAR(30)    NOT NULL,
    name       VARCHAR(100)   NOT NULL,
    brand      VARCHAR(100)   NOT NULL,
    category   VARCHAR(20)    NOT NULL,
    price      DECIMAL(12, 2) NOT NULL,
    stock      INT            NOT NULL,
    version    BIGINT         NOT NULL,
    active     BOOLEAN        NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_catalog_products_code ON catalog_products (code, active);

CREATE TABLE IF NOT EXISTS quotes (
    id            VARCHAR(36)    PRIMARY KEY,
    product_id    BIGINT         NOT NULL,
    product_code  VARCHAR(30)    NOT NULL,
    product_name  VARCHAR(100)   NOT NULL,
    brand         VARCHAR(100)   NOT NULL,
    category      VARCHAR(20)    NOT NULL,
    quantity      INT            NOT NULL,
    customer_type VARCHAR(20)    NOT NULL,
    list_price    DECIMAL(12, 2) NOT NULL,
    unit_price    DECIMAL(12, 2) NOT NULL,
    total         DECIMAL(14, 2) NOT NULL,
    requested_by  VARCHAR(100)   NOT NULL,
    created_at    TIMESTAMP      NOT NULL
);

-- Transactional Outbox de cotizaciones (ver QuoteOutboxRelay)
CREATE TABLE IF NOT EXISTS quote_outbox (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id     VARCHAR(36)   NOT NULL,
    aggregate_id VARCHAR(36)   NOT NULL,
    event_type   VARCHAR(30)   NOT NULL,
    payload      VARCHAR(4000) NOT NULL,
    created_at   TIMESTAMP     NOT NULL,
    published_at TIMESTAMP,
    CONSTRAINT uk_quote_outbox_event UNIQUE (event_id)
);
CREATE INDEX IF NOT EXISTS ix_quote_outbox_pending ON quote_outbox (published_at, id);
