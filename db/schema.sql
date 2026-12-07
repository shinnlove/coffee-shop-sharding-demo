-- 两个实例各执行一次。DDL 只在部署期创建物理表，业务 Mapper 始终使用逻辑表名。
-- 分片条件 bucket_id 也进入主键，查单、占库存与写小票均可用唯一键定位。
CREATE TABLE IF NOT EXISTS sale_stock_0 (
    bucket_id       INT NOT NULL,
    sale_id         BIGINT NOT NULL,
    capacity        INT UNSIGNED NOT NULL COMMENT '该场次分给本桶的套餐总份数',
    available       INT UNSIGNED NOT NULL COMMENT '仍可接受预订的份数',
    PRIMARY KEY (bucket_id, sale_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE IF NOT EXISTS sale_stock_1 LIKE sale_stock_0;

CREATE TABLE IF NOT EXISTS customer_order_0 (
    bucket_id       INT NOT NULL,
    order_id        CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    sale_id         BIGINT NOT NULL,
    user_id         BIGINT NOT NULL,
    request_key     VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    quantity        INT UNSIGNED NOT NULL COMMENT '套餐份数，一单一到两份',
    currency        CHAR(3) CHARACTER SET ascii NOT NULL,
    subtotal_minor  BIGINT UNSIGNED NOT NULL,
    discount_minor  BIGINT UNSIGNED NOT NULL,
    total_minor     BIGINT UNSIGNED NOT NULL,
    status          VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at_ms   BIGINT NOT NULL COMMENT '付款截止的 Unix 毫秒值，所有节点使用 UTC 时间轴',
    PRIMARY KEY (bucket_id, order_id),
    UNIQUE KEY uk_sale_buyer (bucket_id, sale_id, user_id),
    KEY idx_due (bucket_id, status, expires_at_ms, order_id),
    KEY idx_sale (sale_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE IF NOT EXISTS customer_order_1 LIKE customer_order_0;

CREATE TABLE IF NOT EXISTS order_line_0 (
    bucket_id         INT NOT NULL,
    order_id          CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    item_code         VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    item_name         VARCHAR(100) NOT NULL,
    unit_price_minor  BIGINT UNSIGNED NOT NULL,
    quantity          INT UNSIGNED NOT NULL,
    line_total_minor  BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (bucket_id, order_id, item_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE IF NOT EXISTS order_line_1 LIKE order_line_0;

CREATE TABLE IF NOT EXISTS receipt_0 (
    bucket_id     INT NOT NULL,
    order_id      CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    currency      CHAR(3) CHARACTER SET ascii NOT NULL,
    total_minor   BIGINT UNSIGNED NOT NULL,
    paid_at_ms    BIGINT NOT NULL,
    PRIMARY KEY (bucket_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE IF NOT EXISTS receipt_1 LIKE receipt_0;
