-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): orders 의 옛 배송 시간대 컬럼 삭제. 두 파일 중 두 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_delivery_time_cleanup.sql
-- 새 서버 배포가 끝난 것을 확인한 뒤에 실행한다. 먼저 실행하면 떠 있는 옛 서버가 주문을 읽거나 저장하지 못한다.
-- 첫 번째 파일을 실행한 뒤 배포 전까지 옛 서버가 받은 주문의 시간을 옮기고, 옛 컬럼을 지운다.
-- 두 번 실행하면 Unknown column 'delivery_slot' 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

UPDATE orders
   SET delivery_time = MAKETIME(LEFT(delivery_slot, 2), 0, 0), updated_at = updated_at
 WHERE delivery_slot IS NOT NULL AND delivery_time IS NULL;

ALTER TABLE orders
  DROP CHECK ck_orders_delivery,
  DROP COLUMN delivery_slot,
  ADD CONSTRAINT ck_orders_delivery CHECK (
    (split_room_id IS NOT NULL AND delivery_date IS NOT NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NOT NULL AND delivery_time IS NOT NULL));
