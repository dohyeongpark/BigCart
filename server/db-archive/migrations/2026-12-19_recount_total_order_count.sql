-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-19, SCRUM-70, 선택): 상품 누적 주문 수를 수령 완료 주문 기준으로 다시 센다
-- 이 배포 전에는 수령 완료 때 total_order_count 를 올리지 않아서, 배포 서버에서 끝난 주문이 빠져 있다.
-- 05_seed_order.sql 과 같은 규칙(COMPLETED 주문의 PICKED 수량 합)으로 모든 상품을 다시 계산한다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-19_recount_total_order_count.sql
-- 서버를 배포한 뒤에 실행한다. 여러 번 실행해도 결과가 같다.
-- 앱 카탈로그 인기도에는 다음 새벽 4시 버전 올리기 뒤에 반영된다.
-- =====================================================================

SET NAMES utf8mb4;

UPDATE product p
  LEFT JOIN (SELECT oi.product_id, SUM(oi.quantity) AS qty
               FROM order_item oi
               JOIN orders o ON o.id = oi.order_id
              WHERE o.status = 'COMPLETED' AND oi.status = 'PICKED'
              GROUP BY oi.product_id) s ON s.product_id = p.id
   SET p.total_order_count = COALESCE(s.qty, 0);
