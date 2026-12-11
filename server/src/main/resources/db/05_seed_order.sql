-- =====================================================================
-- BigCart seed: demo customer 민지's past orders
-- Hand-written. Used by: 주문내역·재주문(F22), 마이 화면(F07), 후기 작성(F10), Stamp(F14).
--
--   #1 COMPLETED  2026-11-28  신라면·햇반·아몬드, all picked
--                 → 민지 can review 신라면 (4 seed reviews → 5 → A02 summary appears)
--   #2 COMPLETED  2026-12-05  요거트·블루베리·계란, 계란 sold out → partial refund
--   #3 CANCELED   2026-12-08  생수, canceled by the customer before assignment → full refund
--
-- Money rules (spec 5. 금액 규칙), settings from 02_seed_base.sql:
--   fee = item_amount × 0.10 × (1 − 0), delivery_fee = 3,500 (no surcharge)
--   approved_amount = item_amount + fee + delivery_fee
--   partial sold-out: refund = sold-out item amount (fee is not recalculated: still an open spec item)
--   canceled: refund = approved_amount, final_amount = 0
--
-- Delivery address is fictional, 1.4 km from 코스트코 대구점 (within the 20 km delivery range).
-- Receipt images are placeholders: put demo images at these paths under server/uploads/.
-- =====================================================================

USE bigcart;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- Orders (customer 2 = 민지, shopper 3 = 이쇼퍼, store 1 = 코스트코 대구점)
-- ---------------------------------------------------------------------
INSERT INTO orders (id, customer_id, shopper_id, store_id, status, receive_type,
                    address, address_lat, address_lng, locker_id,
                    fee_rate, discount_rate, surcharge_applied,
                    item_amount, fee, delivery_fee, approved_amount, refund_amount, final_amount,
                    receipt_image_url, receipt_total, receipt_match_count, cancel_reason,
                    created_at, updated_at, paid_at, completed_at, canceled_at) VALUES
  (1, 2, 3, 1, 'COMPLETED', 'DELIVERY',
   '대구광역시 북구 복현로 100 (가상 주소) 101동 1203호', 35.8945000, 128.6205000, NULL,
   0.100, 0.000, FALSE,
   86970, 8697, 3500, 99167, 0, 99167,
   '/uploads/receipts/demo-order-1.jpg', 86970, 3, NULL,
   '2026-11-28 10:00:00', '2026-11-28 12:20:00', '2026-11-28 11:30:00', '2026-11-28 12:20:00', NULL),
  (2, 2, 3, 1, 'COMPLETED', 'DELIVERY',
   '대구광역시 북구 복현로 100 (가상 주소) 101동 1203호', 35.8945000, 128.6205000, NULL,
   0.100, 0.000, FALSE,
   58970, 5897, 3500, 68367, 16990, 51377,
   '/uploads/receipts/demo-order-2.jpg', 41980, 2, NULL,
   '2026-12-05 09:30:00', '2026-12-05 11:50:00', '2026-12-05 11:05:00', '2026-12-05 11:50:00', NULL),
  (3, 2, NULL, 1, 'CANCELED', 'DELIVERY',
   '대구광역시 북구 복현로 100 (가상 주소) 101동 1203호', 35.8945000, 128.6205000, NULL,
   0.100, 0.000, FALSE,
   20990, 2099, 3500, 26589, 26589, 0,
   NULL, NULL, NULL, 'CUSTOMER',
   '2026-12-08 21:00:00', '2026-12-08 21:05:00', NULL, NULL, '2026-12-08 21:05:00');

-- ---------------------------------------------------------------------
-- Order items (name and unit price copied from product at order time)
-- ---------------------------------------------------------------------
INSERT INTO order_item (id, order_id, product_id, product_name, quantity, unit_price, status, receipt_price) VALUES
  (1, 1, 124, '농심 신라면 120g x 30개',                        1, 24990, 'PICKED',   24990),
  (2, 1, 115, 'CJ 햇반 둥근햇반 210g x 36',                     1, 39990, 'PICKED',   39990),
  (3, 1,   2, '커클랜드 시그니춰 아몬드 1.36kg',                1, 21990, 'PICKED',   21990),
  (4, 2,  37, '매일 바이오 그릭요거트 무가당 플레인 400G X 6',  1, 21990, 'PICKED',   21990),
  (5, 2,  63, '칠레 블루베리 1kg x 2',                          1, 19990, 'PICKED',   19990),
  (6, 2,  61, '한스팜 자연을품은동물복지란20ea x 2',            1, 16990, 'SOLD_OUT', NULL),
  (7, 3,  25, '커클랜드 시그니춰 먹는 샘물2L x 6 x 6팩',        1, 20990, 'PENDING',  NULL);

-- ---------------------------------------------------------------------
-- Status history (6-step progress bar). changed_by: 2 = customer, 3 = shopper
-- ---------------------------------------------------------------------
INSERT INTO order_status_history (order_id, status, changed_by, changed_at) VALUES
  (1, 'PLACED',     2, '2026-11-28 10:00:00'),
  (1, 'ASSIGNED',   3, '2026-11-28 10:12:00'),
  (1, 'SHOPPING',   3, '2026-11-28 10:55:00'),
  (1, 'PAID',       3, '2026-11-28 11:30:00'),
  (1, 'DELIVERING', 3, '2026-11-28 11:40:00'),
  (1, 'COMPLETED',  3, '2026-11-28 12:20:00'),
  (2, 'PLACED',     2, '2026-12-05 09:30:00'),
  (2, 'ASSIGNED',   3, '2026-12-05 09:41:00'),
  (2, 'SHOPPING',   3, '2026-12-05 10:25:00'),
  (2, 'PAID',       3, '2026-12-05 11:05:00'),
  (2, 'DELIVERING', 3, '2026-12-05 11:15:00'),
  (2, 'COMPLETED',  3, '2026-12-05 11:50:00'),
  (3, 'PLACED',     2, '2026-12-08 21:00:00'),
  (3, 'CANCELED',   2, '2026-12-08 21:05:00');

-- ---------------------------------------------------------------------
-- Stamps: one per COMPLETED order (canceled orders earn none)
-- ---------------------------------------------------------------------
INSERT INTO stamp_history (user_id, order_id, created_at) VALUES
  (2, 1, '2026-11-28 12:20:00'),
  (2, 2, '2026-12-05 11:50:00');

UPDATE users
   SET stamp_count = (SELECT COUNT(*) FROM stamp_history WHERE user_id = 2)
 WHERE id = 2;

-- ---------------------------------------------------------------------
-- Notification inbox (민지)
-- ---------------------------------------------------------------------
INSERT INTO notification (user_id, type, title, body, order_id, created_at) VALUES
  (2, 'STATUS_CHANGED', '배달이 완료됐어요',        '주문하신 상품 3개가 문 앞에 도착했어요.',                          1, '2026-11-28 12:20:00'),
  (2, 'ITEM_SOLD_OUT',  '품절된 상품이 있어요',     '한스팜 자연을품은동물복지란20ea x 2 상품이 품절돼 16,990원을 환불해 드려요.', 2, '2026-12-05 10:48:00'),
  (2, 'STATUS_CHANGED', '배달이 완료됐어요',        '주문하신 상품 2개가 문 앞에 도착했어요.',                          2, '2026-12-05 11:50:00'),
  (2, 'STATUS_CHANGED', '주문이 취소됐어요',        '요청하신 주문이 취소돼 26,589원 전액 환불돼요.',                  3, '2026-12-08 21:05:00');

-- ---------------------------------------------------------------------
-- Popularity: picked quantity in completed orders
-- ---------------------------------------------------------------------
UPDATE product p
  JOIN (SELECT oi.product_id, SUM(oi.quantity) AS qty
          FROM order_item oi JOIN orders o ON o.id = oi.order_id
         WHERE o.status = 'COMPLETED' AND oi.status = 'PICKED'
         GROUP BY oi.product_id) s ON s.product_id = p.id
   SET p.total_order_count = s.qty;
