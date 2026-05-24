-- Inventory Service Schema V1: inventory_items + stock_reservations

CREATE TABLE inventory_items (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    sku_code            VARCHAR(100) UNIQUE NOT NULL,
    product_name        VARCHAR(255) NOT NULL,
    total_quantity      INT          NOT NULL DEFAULT 0,
    reserved_quantity   INT          NOT NULL DEFAULT 0,
    available_quantity  INT          NOT NULL DEFAULT 0,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_quantities CHECK (available_quantity >= 0 AND reserved_quantity >= 0)
);

CREATE INDEX idx_inventory_sku_code ON inventory_items(sku_code);

CREATE TABLE stock_reservations (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            VARCHAR(100) NOT NULL,
    sku_code            VARCHAR(100) NOT NULL REFERENCES inventory_items(sku_code) ON DELETE RESTRICT,
    reserved_quantity   INT          NOT NULL CHECK (reserved_quantity > 0),
    status              VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Prevent duplicate active reservations for same order+sku
CREATE UNIQUE INDEX idx_reservations_active_order_sku
    ON stock_reservations(order_id, sku_code)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_reservations_order_id ON stock_reservations(order_id);
CREATE INDEX idx_reservations_sku_code ON stock_reservations(sku_code);
