-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 소분 구매 방 테이블, 주문의 방 번호·배송 날짜·시간대·취소 사유 추가
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_split_room.sql
-- 소분 구매 API 가 들어간 서버를 배포하기 전에 먼저 실행한다. 새 서버는 주문을 읽을 때부터 이 컬럼을 쓴다.
-- 새 컬럼은 모두 NULL 을 허용하므로 지금 떠 있는 서버는 이 파일을 먼저 실행해도 그대로 돈다.
-- 두 번 실행하면 Table 'split_room' already exists 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE split_room (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  store_id      BIGINT      NOT NULL,
  product_id    BIGINT      NOT NULL,
  host_id       BIGINT      NOT NULL COMMENT '방장(방을 만든 고객)',
  title         VARCHAR(30) NOT NULL,
  bundle_price  INT         NOT NULL COMMENT '방을 만든 때의 묶음 가격',
  total_count   INT         NOT NULL COMMENT '방을 만든 때의 product.share_unit_count',
  unit_price    INT         NOT NULL COMMENT '묶음 가격 ÷ 낱개 수, 100원 단위로 올림',
  status        VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  delivery_date DATE        NOT NULL COMMENT '배송하는 토요일',
  closes_at     DATETIME    NOT NULL COMMENT '모집 마감. 배송일 0시(금요일 밤 12시)',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_split_room_status (status, delivery_date),
  CONSTRAINT fk_split_room_store   FOREIGN KEY (store_id)   REFERENCES store (id),
  CONSTRAINT fk_split_room_product FOREIGN KEY (product_id) REFERENCES product (id),
  CONSTRAINT fk_split_room_host    FOREIGN KEY (host_id)    REFERENCES users (id),
  CONSTRAINT ck_split_room_status  CHECK (status IN ('OPEN', 'FULL', 'CANCELED')),
  CONSTRAINT ck_split_room_amounts CHECK (total_count >= 2 AND bundle_price > 0 AND unit_price > 0)
) ENGINE=InnoDB;

ALTER TABLE orders
  ADD COLUMN split_room_id BIGINT      NULL COMMENT '소분 주문이면 방 id, 일반 주문은 NULL' AFTER store_id,
  ADD COLUMN delivery_date DATE        NULL COMMENT '배송 날짜. 앱이 보내기 전의 일반 주문은 NULL' AFTER request_note,
  ADD COLUMN delivery_slot VARCHAR(10) NULL COMMENT '배송 시간대. 예: 14-16. 소분 주문은 NULL' AFTER delivery_date,
  ADD CONSTRAINT fk_orders_split_room FOREIGN KEY (split_room_id) REFERENCES split_room (id),
  DROP CHECK ck_orders_cancel_reason,
  ADD CONSTRAINT ck_orders_cancel_reason CHECK (cancel_reason IS NULL OR cancel_reason IN
    ('CUSTOMER', 'ALL_SOLD_OUT', 'ROOM_LEFT', 'ROOM_DELETED', 'ROOM_NOT_FILLED', 'NO_SHOPPER')),
  ADD CONSTRAINT ck_orders_delivery CHECK (
    (split_room_id IS NOT NULL AND delivery_date IS NOT NULL AND delivery_slot IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NULL AND delivery_slot IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NOT NULL AND delivery_slot IS NOT NULL
        AND delivery_slot IN ('14-16', '16-18', '18-20')));
