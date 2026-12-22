-- =====================================================================
-- 시연용 소분 방 3개. 배송일은 실행한 날을 기준으로 서버와 같은 규칙(2일 뒤부터 처음 오는 토요일)으로 정한다.
--   1) 신라면 24/30, 모집 중: 고객이 6개를 주문하면 방이 다 찬다
--   2) 스팸 2/6, 모집 중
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

INSERT INTO split_room (store_id, product_id, host_id, title, bundle_price, total_count, unit_price, delivery_date, closes_at)
SELECT 1, id, 101, '라면 한 봉지도 좋아요', price, share_unit_count,
       CEIL(price / share_unit_count / 100) * 100, @delivery_date, @delivery_date
  FROM product WHERE id = 124;
SET @ramen = LAST_INSERT_ID();

INSERT INTO split_room (store_id, product_id, host_id, title, bundle_price, total_count, unit_price, delivery_date, closes_at)
SELECT 2, id, 104, '스팸 나눠 살 분 구해요', price, share_unit_count,
       CEIL(price / share_unit_count / 100) * 100, @delivery_date, @delivery_date
  FROM product WHERE id = 354;
SET @spam = LAST_INSERT_ID();

INSERT INTO split_room (store_id, product_id, host_id, title, bundle_price, total_count, unit_price, status, delivery_date, closes_at)
SELECT 1, id, 105, '참치캔 10개 같이 사요', price, share_unit_count,
       CEIL(price / share_unit_count / 100) * 100, 'FULL', @delivery_date, @delivery_date
  FROM product WHERE id = 134;
SET @tuna = LAST_INSERT_ID();

INSERT INTO orders (customer_id, store_id, split_room_id, address, address_lat, address_lng, delivery_date,
                    fee_rate, item_amount, fee, delivery_fee, approved_amount)
SELECT customer_id, store_id, room_id, address, lat, lng, delivery_date,
       0.100, item_amount, fee, 3500, item_amount + fee + 3500
  FROM (SELECT m.*, r.store_id, r.delivery_date,
               m.quantity * r.unit_price AS item_amount,
               CEIL(m.quantity * r.unit_price * 0.10 / 100) * 100 AS fee
          FROM (SELECT @ramen AS room_id, 101 AS customer_id, 9 AS quantity,
                       '대구광역시 북구 산격로 11 (가상 주소) 302호' AS address, 35.8968 AS lat, 128.6142 AS lng
                UNION ALL SELECT @ramen, 102, 9, '대구광역시 북구 대현로 22 (가상 주소) 105동 1201호', 35.8851, 128.6089
                UNION ALL SELECT @ramen, 103, 6, '대구광역시 동구 신암로 33 (가상 주소) 201호', 35.8842, 128.6243
                UNION ALL SELECT @spam,  104, 2, '대구광역시 동구 신서로 44 (가상 주소) 502호', 35.8731, 128.7182
                UNION ALL SELECT @tuna,  105, 4, '대구광역시 북구 침산로 55 (가상 주소) 101동 703호', 35.8879, 128.5921
                UNION ALL SELECT @tuna,  106, 3, '대구광역시 북구 복현로 66 (가상 주소) 401호', 35.8956, 128.6231
                UNION ALL SELECT @tuna,  107, 3, '대구광역시 동구 효목로 77 (가상 주소) 203호', 35.8783, 128.6432) m
          JOIN split_room r ON r.id = m.room_id) d;

INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price)
SELECT o.id, p.id, p.name, o.item_amount / r.unit_price, r.unit_price
  FROM orders o
  JOIN split_room r ON r.id = o.split_room_id
  JOIN product p ON p.id = r.product_id
 WHERE r.id IN (@ramen, @spam, @tuna);

INSERT INTO order_status_history (order_id, status, changed_by)
SELECT id, 'PLACED', customer_id FROM orders WHERE split_room_id IN (@ramen, @spam, @tuna);

COMMIT;

SELECT r.id, r.title, r.status, SUM(oi.quantity) AS collected, r.total_count, r.unit_price, r.delivery_date
  FROM split_room r
  JOIN orders o ON o.split_room_id = r.id
  JOIN order_item oi ON oi.order_id = o.id
 WHERE r.id IN (@ramen, @spam, @tuna)
 GROUP BY r.id;
