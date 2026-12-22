-- =====================================================================
-- 시연용 소분 방 3개. 배송일은 실행한 날을 기준으로 서버와 같은 규칙(2일 뒤부터 처음 오는 토요일)으로 정한다.
--   1) 신라면 24/30, 모집 중: 고객이 6개를 주문하면 방이 다 찬다
--   2) 스팸 2/6 + 참치 3/10, 모집 중: 상품이 두 개인 방
--   3) 참치 10/10, 다 참: 쇼퍼의 새 주문 목록에 바로 보인다
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-demo/split_rooms.sql
-- 실행할 때마다 방 3개가 새로 생긴다. 있던 방과 주문은 건드리지 않는다.
-- 참여자는 04_seed_review.sql 의 후기 작성자(101~107)이고 배송지는 가상 주소다.
-- 금액은 02_seed_base.sql 의 설정값(수수료 10%, 배송비 3,500원)과 등급 할인 0% 기준이다.
-- =====================================================================

SET NAMES utf8mb4;

START TRANSACTION;

SET @first_day = CURRENT_DATE + INTERVAL 2 DAY;
SET @delivery_date = @first_day + INTERVAL (7 - DAYOFWEEK(@first_day)) DAY;

INSERT INTO split_room (store_id, host_id, title, status, delivery_date, closes_at)
VALUES (1, 101, '라면 한 봉지도 좋아요', 'OPEN', @delivery_date, @delivery_date);
SET @ramen = LAST_INSERT_ID();

INSERT INTO split_room (store_id, host_id, title, status, delivery_date, closes_at)
VALUES (2, 104, '스팸이랑 참치 나눠 살 분 구해요', 'OPEN', @delivery_date, @delivery_date);
SET @spam = LAST_INSERT_ID();

INSERT INTO split_room (store_id, host_id, title, status, delivery_date, closes_at)
VALUES (1, 105, '참치캔 10개 같이 사요', 'FULL', @delivery_date, @delivery_date);
SET @tuna = LAST_INSERT_ID();

INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price)
SELECT r.room_id, p.id, p.price, p.share_unit_count, CEIL(p.price / p.share_unit_count / 100) * 100
  FROM (SELECT 1 AS seq, @ramen AS room_id, 124 AS product_id
        UNION ALL SELECT 2, @spam, 354
        UNION ALL SELECT 3, @spam, 134
        UNION ALL SELECT 4, @tuna, 134) r
  JOIN product p ON p.id = r.product_id
 ORDER BY r.seq;

-- 참여자가 고른 상품과 낱개 수. 주문과 품목을 같은 값으로 만든다.
CREATE TEMPORARY TABLE demo_pick (room_id BIGINT, customer_id BIGINT, product_id BIGINT, quantity INT);
INSERT INTO demo_pick VALUES
  (@ramen, 101, 124, 9), (@ramen, 102, 124, 9), (@ramen, 103, 124, 6),
  (@spam, 104, 354, 2), (@spam, 104, 134, 3),
  (@tuna, 105, 134, 4), (@tuna, 106, 134, 3), (@tuna, 107, 134, 3);

INSERT INTO orders (customer_id, store_id, split_room_id, address, address_lat, address_lng, delivery_date,
                    fee_rate, item_amount, fee, delivery_fee, approved_amount)
SELECT d.customer_id, r.store_id, r.id, a.address, a.lat, a.lng, r.delivery_date,
       0.100, d.item_amount, d.fee, 3500, d.item_amount + d.fee + 3500
  FROM (SELECT m.room_id, m.customer_id, SUM(m.quantity * rp.unit_price) AS item_amount,
               CEIL(SUM(m.quantity * rp.unit_price) * 0.10 / 100) * 100 AS fee
          FROM demo_pick m
          JOIN split_room_product rp ON rp.split_room_id = m.room_id AND rp.product_id = m.product_id
         GROUP BY m.room_id, m.customer_id) d
  JOIN split_room r ON r.id = d.room_id
  JOIN (SELECT 101 AS customer_id, '대구광역시 북구 산격로 11 (가상 주소) 302호' AS address, 35.8968 AS lat, 128.6142 AS lng
        UNION ALL SELECT 102, '대구광역시 북구 대현로 22 (가상 주소) 105동 1201호', 35.8851, 128.6089
        UNION ALL SELECT 103, '대구광역시 동구 신암로 33 (가상 주소) 201호', 35.8842, 128.6243
        UNION ALL SELECT 104, '대구광역시 동구 신서로 44 (가상 주소) 502호', 35.8731, 128.7182
        UNION ALL SELECT 105, '대구광역시 북구 침산로 55 (가상 주소) 101동 703호', 35.8879, 128.5921
        UNION ALL SELECT 106, '대구광역시 북구 복현로 66 (가상 주소) 401호', 35.8956, 128.6231
        UNION ALL SELECT 107, '대구광역시 동구 효목로 77 (가상 주소) 203호', 35.8783, 128.6432) a
    ON a.customer_id = d.customer_id
 ORDER BY d.room_id, d.customer_id;

INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price)
SELECT o.id, p.id, p.name, m.quantity, rp.unit_price
  FROM demo_pick m
  JOIN orders o ON o.split_room_id = m.room_id AND o.customer_id = m.customer_id
  JOIN split_room_product rp ON rp.split_room_id = m.room_id AND rp.product_id = m.product_id
  JOIN product p ON p.id = m.product_id
 ORDER BY o.id, rp.id;

DROP TEMPORARY TABLE demo_pick;

INSERT INTO order_status_history (order_id, status, changed_by)
SELECT id, 'PLACED', customer_id FROM orders WHERE split_room_id IN (@ramen, @spam, @tuna);

COMMIT;

SELECT r.id, r.title, r.status, p.name, rp.bundle_count, rp.unit_price, r.delivery_date,
       (SELECT SUM(oi.quantity) FROM orders o JOIN order_item oi ON oi.order_id = o.id
         WHERE o.split_room_id = r.id AND oi.product_id = rp.product_id) AS collected
  FROM split_room r
  JOIN split_room_product rp ON rp.split_room_id = r.id
  JOIN product p ON p.id = rp.product_id
 WHERE r.id IN (@ramen, @spam, @tuna)
 ORDER BY rp.id;
