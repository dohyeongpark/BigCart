-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-28): 같은 주문이 두 번 만들어지지 않게 앱이 보내는 값(client_order_key) 컬럼 추가.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-28_order_client_key.sql
-- 새 서버를 배포하기 전에 먼저 실행한다. 새 서버는 주문을 저장할 때부터 이 컬럼을 쓴다.
-- 컬럼이 NULL 을 받으므로 지금 떠 있는 서버는 이 파일을 먼저 실행해도 그대로 돈다.
-- 이미 있는 주문은 NULL 로 남는다(NULL 끼리는 UNIQUE 에 걸리지 않는다).
-- 두 번 실행하면 Duplicate column name 'client_order_key' 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE orders
  ADD COLUMN client_order_key VARCHAR(64) NULL
    COMMENT '앱이 주문서마다 만드는 값. 같은 값으로 다시 온 주문은 새로 만들지 않는다' AFTER split_room_id,
  ADD UNIQUE KEY uk_orders_client_key (customer_id, client_order_key);
