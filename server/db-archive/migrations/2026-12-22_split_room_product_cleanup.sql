-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): split_room 의 옛 상품 컬럼 삭제. 두 파일 중 두 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_split_room_product_cleanup.sql
-- 새 서버 배포가 끝난 것을 확인한 뒤에 실행한다. 먼저 실행하면 떠 있는 옛 서버가 주문 목록을 읽지 못한다.
-- 첫 번째 파일을 실행한 뒤 배포 전까지 옛 서버에서 만든 방의 상품을 옮기고, 옛 컬럼을 지운다.
-- 두 번 실행하면 Unknown column 'r.product_id' 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price)
SELECT r.id, r.product_id, r.bundle_price, r.total_count, r.unit_price
  FROM split_room r
 WHERE r.product_id IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM split_room_product rp WHERE rp.split_room_id = r.id)
 ORDER BY r.id;

ALTER TABLE split_room
  DROP FOREIGN KEY fk_split_room_product,
  DROP CHECK ck_split_room_amounts,
  DROP COLUMN product_id,
  DROP COLUMN bundle_price,
  DROP COLUMN total_count,
  DROP COLUMN unit_price;
