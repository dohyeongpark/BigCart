-- =====================================================================
-- BigCart DDL (MySQL 8.4)
-- Runs automatically when the bigcart-mysql container starts with an empty volume.
-- To run by hand: mysql -u root -p < 01_schema.sql
-- Money columns are whole won (INT). Coordinates are DECIMAL(10,7).
-- =====================================================================

CREATE DATABASE IF NOT EXISTS bigcart
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;
USE bigcart;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. Settings that can change without code changes
--    keys: fee_rate, delivery_fee, surcharge_fee, surcharge_on, catalog_version
-- ---------------------------------------------------------------------
CREATE TABLE app_setting (
  setting_key   VARCHAR(50)  NOT NULL,
  setting_value VARCHAR(500) NOT NULL,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (setting_key)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 2. Members (customer, shopper, admin)
-- ---------------------------------------------------------------------
CREATE TABLE users (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  email         VARCHAR(100) NOT NULL,
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt',
  name          VARCHAR(50)  NOT NULL,
  phone         VARCHAR(20)  NOT NULL,
  role          VARCHAR(20)  NOT NULL,
  stamp_count   INT          NOT NULL DEFAULT 0,
  fcm_token     VARCHAR(255) NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_email (email),
  CONSTRAINT ck_users_role CHECK (role IN ('CUSTOMER', 'SHOPPER', 'ADMIN')),
  CONSTRAINT ck_users_stamp CHECK (stamp_count >= 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 3. Shopper membership card review (one row per submission; latest row decides)
-- ---------------------------------------------------------------------
CREATE TABLE shopper_membership (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  user_id        BIGINT       NOT NULL,
  card_image_url VARCHAR(500) NOT NULL,
  status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  reject_reason  VARCHAR(255) NULL,
  submitted_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  reviewed_at    DATETIME     NULL,
  reviewed_by    BIGINT       NULL COMMENT 'admin users.id',
  PRIMARY KEY (id),
  KEY idx_membership_user (user_id, id),
  KEY idx_membership_status (status, submitted_at),
  CONSTRAINT fk_membership_user     FOREIGN KEY (user_id)     REFERENCES users (id),
  CONSTRAINT fk_membership_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
  CONSTRAINT ck_membership_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 4. Stores (Costco Daegu, Daegu Innovation City). Products are shared.
-- ---------------------------------------------------------------------
CREATE TABLE store (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  name               VARCHAR(50)   NOT NULL,
  address            VARCHAR(255)  NOT NULL,
  lat                DECIMAL(10,7) NOT NULL,
  lng                DECIMAL(10,7) NOT NULL,
  tel                VARCHAR(20)   NULL,
  arrive_radius_m    INT           NOT NULL DEFAULT 200,
  delivery_radius_km INT           NOT NULL DEFAULT 20,
  PRIMARY KEY (id),
  CONSTRAINT ck_store_radius CHECK (arrive_radius_m > 0 AND delivery_radius_km > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 5. Pickup lockers (NFC tag payload: bigcart://pickup/{code})
-- ---------------------------------------------------------------------
CREATE TABLE pickup_locker (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  store_id    BIGINT        NOT NULL,
  code        VARCHAR(20)   NOT NULL COMMENT 'e.g. A-03',
  name        VARCHAR(50)   NOT NULL,
  address     VARCHAR(255)  NOT NULL,
  lat         DECIMAL(10,7) NOT NULL,
  lng         DECIMAL(10,7) NOT NULL,
  nfc_payload VARCHAR(100)  NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_locker_code (code),
  UNIQUE KEY uk_locker_nfc (nfc_payload),
  KEY idx_locker_store (store_id),
  CONSTRAINT fk_locker_store FOREIGN KEY (store_id) REFERENCES store (id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 6. Products (shared by both stores; zone groups items on the shopper screen)
-- ---------------------------------------------------------------------
CREATE TABLE product (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  name              VARCHAR(100) NOT NULL,
  category          VARCHAR(30)  NOT NULL,
  zone              VARCHAR(30)  NOT NULL COMMENT 'store area, e.g. refrigerated/dairy, bakery',
  price             INT          NOT NULL,
  unit_desc         VARCHAR(50)  NOT NULL COMMENT 'pack size, e.g. 1.13kg, 500ml x 40',
  unit_price        INT          NULL     COMMENT 'price per unit_basis',
  unit_basis        VARCHAR(20)  NULL     COMMENT 'e.g. 100g, 1L, 1ea',
  image             VARCHAR(500) NULL,
  tags              VARCHAR(500) NULL     COMMENT 'comma-separated keywords for on-device search',
  total_order_count INT          NOT NULL DEFAULT 0,
  rating_avg        DECIMAL(2,1) NOT NULL DEFAULT 0.0,
  review_count      INT          NOT NULL DEFAULT 0,
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_product_category (category),
  KEY idx_product_popular (total_order_count),
  CONSTRAINT ck_product_price  CHECK (price > 0),
  CONSTRAINT ck_product_counts CHECK (total_order_count >= 0 AND review_count >= 0),
  CONSTRAINT ck_product_rating CHECK (rating_avg BETWEEN 0 AND 5)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 7. Orders
--    status: PLACED -> ASSIGNED -> SHOPPING -> PAID -> DELIVERING -> COMPLETED, or CANCELED
--    fee_rate / discount_rate / surcharge_applied are copied at order time.
-- ---------------------------------------------------------------------
CREATE TABLE orders (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  customer_id         BIGINT        NOT NULL,
  shopper_id          BIGINT        NULL,
  store_id            BIGINT        NOT NULL,
  status              VARCHAR(20)   NOT NULL DEFAULT 'PLACED',
  receive_type        VARCHAR(20)   NOT NULL,
  address             VARCHAR(255)  NULL COMMENT 'DELIVERY only',
  address_lat         DECIMAL(10,7) NULL,
  address_lng         DECIMAL(10,7) NULL,
  locker_id           BIGINT        NULL COMMENT 'PICKUP only',
  fee_rate            DECIMAL(4,3)  NOT NULL COMMENT 'e.g. 0.100',
  discount_rate       DECIMAL(4,3)  NOT NULL DEFAULT 0.000 COMMENT 'grade discount on fee',
  surcharge_applied   BOOLEAN       NOT NULL DEFAULT FALSE,
  item_amount         INT           NOT NULL,
  fee                 INT           NOT NULL,
  delivery_fee        INT           NOT NULL,
  approved_amount     INT           NOT NULL COMMENT 'mock payment approved at order time',
  refund_amount       INT           NOT NULL DEFAULT 0,
  final_amount        INT           NULL     COMMENT 'set at PAID (or 0 when canceled)',
  receipt_image_url   VARCHAR(500)  NULL     COMMENT 'cropped items/prices/total area only',
  receipt_total       INT           NULL     COMMENT 'total read by OCR',
  receipt_match_count INT           NULL     COMMENT 'items matched with the order',
  cancel_reason       VARCHAR(20)   NULL,
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  paid_at             DATETIME      NULL,
  completed_at        DATETIME      NULL,
  canceled_at         DATETIME      NULL,
  PRIMARY KEY (id),
  KEY idx_orders_status_created (status, created_at),
  KEY idx_orders_customer (customer_id, created_at),
  KEY idx_orders_shopper (shopper_id, status),
  CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users (id),
  CONSTRAINT fk_orders_shopper  FOREIGN KEY (shopper_id)  REFERENCES users (id),
  CONSTRAINT fk_orders_store    FOREIGN KEY (store_id)    REFERENCES store (id),
  CONSTRAINT fk_orders_locker   FOREIGN KEY (locker_id)   REFERENCES pickup_locker (id),
  CONSTRAINT ck_orders_status CHECK (status IN
    ('PLACED', 'ASSIGNED', 'SHOPPING', 'PAID', 'DELIVERING', 'COMPLETED', 'CANCELED')),
  CONSTRAINT ck_orders_receive_type CHECK (receive_type IN ('DELIVERY', 'PICKUP')),
  CONSTRAINT ck_orders_receive_target CHECK (
    (receive_type = 'DELIVERY' AND address IS NOT NULL AND address_lat IS NOT NULL AND address_lng IS NOT NULL)
    OR (receive_type = 'PICKUP' AND locker_id IS NOT NULL)),
  CONSTRAINT ck_orders_cancel_reason CHECK (cancel_reason IS NULL OR cancel_reason IN ('CUSTOMER', 'ALL_SOLD_OUT')),
  CONSTRAINT ck_orders_amounts CHECK (
    item_amount >= 0 AND fee >= 0 AND delivery_fee >= 0 AND approved_amount >= 0
    AND refund_amount >= 0 AND refund_amount <= approved_amount
    AND (final_amount IS NULL OR final_amount >= 0))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 8. Order items (name and unit price copied at order time)
-- ---------------------------------------------------------------------
CREATE TABLE order_item (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  order_id      BIGINT       NOT NULL,
  product_id    BIGINT       NOT NULL,
  product_name  VARCHAR(100) NOT NULL,
  quantity      INT          NOT NULL,
  unit_price    INT          NOT NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  receipt_price INT          NULL COMMENT 'line amount read from the receipt',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_order_item_order (order_id),
  KEY idx_order_item_product (product_id),
  CONSTRAINT fk_order_item_order   FOREIGN KEY (order_id)   REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT fk_order_item_product FOREIGN KEY (product_id) REFERENCES product (id),
  CONSTRAINT ck_order_item_status CHECK (status IN ('PENDING', 'PICKED', 'SOLD_OUT')),
  CONSTRAINT ck_order_item_qty    CHECK (quantity > 0 AND unit_price >= 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 9. Order status history (6-step progress bar times). changed_by NULL = system
-- ---------------------------------------------------------------------
CREATE TABLE order_status_history (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  order_id   BIGINT      NOT NULL,
  status     VARCHAR(20) NOT NULL,
  changed_by BIGINT      NULL,
  changed_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_history_order (order_id, changed_at),
  CONSTRAINT fk_history_order FOREIGN KEY (order_id)   REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT fk_history_user  FOREIGN KEY (changed_by) REFERENCES users (id),
  CONSTRAINT ck_history_status CHECK (status IN
    ('PLACED', 'ASSIGNED', 'SHOPPING', 'PAID', 'DELIVERING', 'COMPLETED', 'CANCELED'))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 10. Reviews. Seed reviews have no order item (is_seed = TRUE).
--     One review per order item: UNIQUE allows many NULLs.
-- ---------------------------------------------------------------------
CREATE TABLE review (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  user_id       BIGINT        NOT NULL,
  product_id    BIGINT        NOT NULL,
  order_item_id BIGINT        NULL,
  rating        TINYINT       NOT NULL,
  content       VARCHAR(1000) NOT NULL,
  is_seed       BOOLEAN       NOT NULL DEFAULT FALSE,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_order_item (order_item_id),
  KEY idx_review_product (product_id, created_at),
  KEY idx_review_user (user_id),
  CONSTRAINT fk_review_user       FOREIGN KEY (user_id)       REFERENCES users (id),
  CONSTRAINT fk_review_product    FOREIGN KEY (product_id)    REFERENCES product (id),
  CONSTRAINT fk_review_order_item FOREIGN KEY (order_item_id) REFERENCES order_item (id),
  CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5),
  CONSTRAINT ck_review_source CHECK (is_seed = TRUE OR order_item_id IS NOT NULL)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 11. AI review summary cache (A02)
-- ---------------------------------------------------------------------
CREATE TABLE review_summary (
  product_id      BIGINT      NOT NULL,
  pros            VARCHAR(100) NOT NULL,
  cons            VARCHAR(100) NOT NULL,
  recommended_for VARCHAR(100) NOT NULL,
  based_on_count  INT         NOT NULL COMMENT 'review_count when generated',
  model           VARCHAR(50) NOT NULL,
  updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (product_id),
  CONSTRAINT fk_summary_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 12. Stamp history: one stamp per completed order
-- ---------------------------------------------------------------------
CREATE TABLE stamp_history (
  id         BIGINT   NOT NULL AUTO_INCREMENT,
  user_id    BIGINT   NOT NULL,
  order_id   BIGINT   NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_stamp_order (order_id),
  KEY idx_stamp_user (user_id),
  CONSTRAINT fk_stamp_user  FOREIGN KEY (user_id)  REFERENCES users (id),
  CONSTRAINT fk_stamp_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 13. Notification inbox (type drives the app's FCM handling)
-- ---------------------------------------------------------------------
CREATE TABLE notification (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  type       VARCHAR(30)  NOT NULL,
  title      VARCHAR(100) NOT NULL,
  body       VARCHAR(255) NOT NULL,
  order_id   BIGINT       NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_notification_user (user_id, created_at),
  CONSTRAINT fk_notification_user  FOREIGN KEY (user_id)  REFERENCES users (id),
  CONSTRAINT fk_notification_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT ck_notification_type CHECK (type IN
    ('STATUS_CHANGED', 'ITEM_PICKED', 'ITEM_SOLD_OUT', 'AUTO_CANCELED', 'STORE_ARRIVED', 'MEMBERSHIP_RESULT'))
) ENGINE=InnoDB;
