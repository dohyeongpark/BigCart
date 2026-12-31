-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 희망 배송 시간 컬럼 추가. 두 파일 중 첫 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_delivery_time.sql
-- 배송 시간을 입력받는 새 서버를 배포하기 전에 먼저 실행한다. 새 서버는 주문을 읽을 때부터 이 컬럼을 쓴다.
-- 옛 컬럼(delivery_slot)은 남겨 두므로 지금 떠 있는 서버는 이 파일을 먼저 실행해도 그대로 돈다.
-- 이미 있는 주문은 옛 시간대의 시작 시각을 옮긴다(14-16 은 14:00).
-- 두 번 실행하면 Duplicate column name 'delivery_time' 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE orders
  ADD COLUMN delivery_time TIME NULL COMMENT '고객이 고른 희망 배송 시간. 소분 주문은 NULL' AFTER delivery_date,
  DROP CHECK ck_orders_delivery,
  ADD CONSTRAINT ck_orders_delivery CHECK (
    (split_room_id IS NOT NULL AND delivery_date IS NOT NULL AND delivery_slot IS NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NULL AND delivery_slot IS NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NOT NULL AND (delivery_slot IS NOT NULL OR delivery_time IS NOT NULL)));

UPDATE orders
   SET delivery_time = MAKETIME(LEFT(delivery_slot, 2), 0, 0), updated_at = updated_at
 WHERE delivery_slot IS NOT NULL;
