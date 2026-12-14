-- =====================================================================
-- BigCart 시드: 시연 고객 민지의 과거 주문
-- 직접 작성한 파일. 쓰는 곳: 주문내역·재주문(F22), 마이 화면(F07), 후기 작성(F10), Stamp(F14)
--
--   #1 COMPLETED  2026-11-28  신라면·햇반·아몬드, 모두 담음
--                 → 민지가 신라면 후기를 쓸 수 있다 (시드 후기 4개 → 5개가 되면 A02 요약이 보인다)
--   #2 COMPLETED  2026-12-05  요거트·블루베리·계란, 계란 품절 → 부분 환불
--   #3 CANCELED   2026-12-08  생수, 배정 전에 고객이 취소 → 전액 환불
--
-- 금액 규칙 (명세서 5. 금액 규칙), 설정값은 02_seed_base.sql 기준:
--   fee = item_amount × 0.10 × (1 − 0), delivery_fee = 3,500 (할증 없음)
--   approved_amount = item_amount + fee + delivery_fee
--   일부 품절: refund = 품절 품목 금액 (수수료는 다시 계산하지 않음: 명세서 미정 항목)
--   취소: refund = approved_amount, final_amount = 0
--
-- 배송지는 가상 주소로, 코스트코 대구점에서 1.4km 거리다 (배송 가능 범위 20km 안).
-- 영수증 이미지는 자리만 잡아 둔 것이다: 시연 전에 server/uploads/ 아래 이 경로에 이미지를 넣는다.
-- =====================================================================

USE bigcart;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 주문 (고객 2 = 민지, 쇼퍼 3 = 이쇼퍼, 매장 1 = 코스트코 대구점)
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
-- 주문 품목 (상품명과 단가는 주문 시점의 product 값을 복사)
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
-- 상태 이력 (6단계 진행 바). changed_by: 2 = 고객, 3 = 쇼퍼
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
-- Stamp: COMPLETED 주문당 1개 (취소된 주문은 없음)
-- ---------------------------------------------------------------------
INSERT INTO stamp_history (user_id, order_id, created_at) VALUES
  (2, 1, '2026-11-28 12:20:00'),
  (2, 2, '2026-12-05 11:50:00');

UPDATE users
   SET stamp_count = (SELECT COUNT(*) FROM stamp_history WHERE user_id = 2)
 WHERE id = 2;

-- ---------------------------------------------------------------------
-- 알림함 (민지)
-- ---------------------------------------------------------------------
INSERT INTO notification (user_id, type, title, body, order_id, created_at) VALUES
  (2, 'STATUS_CHANGED', '배달이 완료됐어요',        '주문하신 상품 3개가 문 앞에 도착했어요.',                          1, '2026-11-28 12:20:00'),
  (2, 'ITEM_SOLD_OUT',  '품절된 상품이 있어요',     '한스팜 자연을품은동물복지란20ea x 2 상품이 품절돼 16,990원을 환불해 드려요.', 2, '2026-12-05 10:48:00'),
  (2, 'STATUS_CHANGED', '배달이 완료됐어요',        '주문하신 상품 2개가 문 앞에 도착했어요.',                          2, '2026-12-05 11:50:00'),
  (2, 'STATUS_CHANGED', '주문이 취소됐어요',        '요청하신 주문이 취소돼 26,589원 전액 환불돼요.',                  3, '2026-12-08 21:05:00');

-- ---------------------------------------------------------------------
-- 인기도: 수령 완료된 주문에서 담은 수량
-- ---------------------------------------------------------------------
UPDATE product p
  JOIN (SELECT oi.product_id, SUM(oi.quantity) AS qty
          FROM order_item oi JOIN orders o ON o.id = oi.order_id
         WHERE o.status = 'COMPLETED' AND oi.status = 'PICKED'
         GROUP BY oi.product_id) s ON s.product_id = p.id
   SET p.total_order_count = s.qty;
