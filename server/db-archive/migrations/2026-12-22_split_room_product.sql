-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 소분 방 하나에 상품을 여러 개 담는 테이블 추가. 두 파일 중 첫 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_split_room_product.sql
-- 방마다 상품이 여러 개인 서버를 배포하기 전에 실행한다. 새 서버는 주문 목록을 읽을 때부터 이 테이블을 쓴다.
-- split_room 의 옛 컬럼은 남기고 NULL 만 허용한다. 그래서 지금 떠 있는 서버는 이 파일을 먼저 실행해도 그대로 돈다.
-- 배포가 끝나면 2026-12-22_split_room_product_cleanup.sql 을 실행한다.
-- 두 번 실행하면 Table 'split_room_product' already exists 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE split_room_product (
  id            BIGINT NOT NULL AUTO_INCREMENT COMMENT '방장이 고른 순서',
  split_room_id BIGINT NOT NULL,
  product_id    BIGINT NOT NULL,
  bundle_price  INT    NOT NULL COMMENT '방을 만든 때의 묶음 가격',
  bundle_count  INT    NOT NULL COMMENT '방을 만든 때의 product.share_unit_count',
  unit_price    INT    NOT NULL COMMENT '묶음 가격 ÷ 낱개 수, 100원 단위로 올림',
  PRIMARY KEY (id),
  UNIQUE KEY uk_split_room_product (split_room_id, product_id),
  CONSTRAINT fk_split_room_product_room    FOREIGN KEY (split_room_id) REFERENCES split_room (id),
  CONSTRAINT fk_split_room_product_product FOREIGN KEY (product_id)    REFERENCES product (id),
  CONSTRAINT ck_split_room_product_amounts CHECK (bundle_count >= 2 AND bundle_price > 0 AND unit_price > 0)
) ENGINE=InnoDB;

INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price)
SELECT id, product_id, bundle_price, total_count, unit_price FROM split_room ORDER BY id;

ALTER TABLE split_room
  MODIFY COLUMN product_id   BIGINT NULL,
  MODIFY COLUMN bundle_price INT    NULL,
  MODIFY COLUMN total_count  INT    NULL,
  MODIFY COLUMN unit_price   INT    NULL;
