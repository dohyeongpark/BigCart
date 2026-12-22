-- =====================================================================
-- 시연용 누적 구매 횟수 (product.total_order_count). db-demo/reviews.sql 로 후기를 넣은 뒤에 실행한다.
-- 후기만 많고 구매 횟수는 0 에 가까워 어색하므로, 상품마다 후기 수의 1.2~3배를 구매 횟수로 넣는다.
--   구매 횟수 = 올림(후기 수 x 배수) + 실제로 수령 완료한 주문의 담은 수량
--   배수는 상품 번호로 정해지는 1.200 ~ 2.999 사이 값이다(상품마다 다르고, 다시 실행해도 같은 값).
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-demo/order_counts.sql
-- 여러 번 실행해도 결과가 같다: 지금 값에 더하지 않고 후기 수와 수령 완료 주문으로 처음부터 다시 계산한다.
-- 후기가 없는 상품은 수령 완료 주문 수량만 남는다. 후기 수가 바뀌면 다시 실행해야 맞는다.
-- 상품 목록의 인기순에는 바로 반영되고, 앱 카탈로그(A01 인기순)에는 다음 새벽 4시 버전 올리기 뒤에 반영된다.
-- 되돌리기: db-migration/2026-12-19_recount_total_order_count.sql 을 실행한다(수령 완료 주문 기준으로 되돌아간다).
-- =====================================================================

SET NAMES utf8mb4;

UPDATE product p
  LEFT JOIN (SELECT oi.product_id, SUM(oi.quantity) AS qty
               FROM order_item oi
               JOIN orders o ON o.id = oi.order_id
              WHERE o.status = 'COMPLETED' AND oi.status = 'PICKED'
              GROUP BY oi.product_id) s ON s.product_id = p.id
   SET p.total_order_count =
         CEIL(p.review_count * (1.2 + (CRC32(CONCAT('demo-order-count-', p.id)) % 1800) / 1000))
         + COALESCE(s.qty, 0);
