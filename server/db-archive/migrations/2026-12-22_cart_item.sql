-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 회원별 장바구니 테이블 추가
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_cart_item.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버가 cart_item 을 읽고 쓴다).
-- IF NOT EXISTS 라 두 번 실행해도 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS cart_item (
  user_id    BIGINT      NOT NULL,
  product_id BIGINT      NOT NULL,
  quantity   INT         NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id, product_id),
  KEY idx_cart_item_product (product_id),
  CONSTRAINT fk_cart_item_user    FOREIGN KEY (user_id)    REFERENCES users (id)   ON DELETE CASCADE,
  CONSTRAINT fk_cart_item_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE,
  CONSTRAINT ck_cart_item_qty     CHECK (quantity BETWEEN 1 AND 999)
) ENGINE=InnoDB;
