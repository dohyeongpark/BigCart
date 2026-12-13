-- =====================================================================
-- BigCart seed: settings, stores, pickup lockers, demo accounts
-- Hand-written (not generated). Products are in 03_seed_product.sql.
--
-- Store addresses, coordinates and phone: Costco Korea store API
--   (https://www.costco.co.kr/rest/v2/korea/stores), checked 2026-12-11.
--   1899-9900 is Costco Korea's main number, shared by both stores.
-- Pickup lockers are fictional demo data, placed at each store's coordinates.
--
-- Demo accounts all share one demo password. It is shared within the team separately, not in this repo.
--   (BCrypt $2a$, cost 10. For local/demo use only.)
-- =====================================================================

USE bigcart;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- Settings (spec 5. 금액 규칙). Change values here, not in code.
-- catalog_version: raise it whenever product data changes (GET /api/catalog?version=)
-- ---------------------------------------------------------------------
INSERT INTO app_setting (setting_key, setting_value) VALUES
  ('fee_rate',        '0.10'),
  ('delivery_fee',    '3500'),
  ('surcharge_fee',   '4500'),
  ('surcharge_on',    'false'),
  ('catalog_version', '2');

-- ---------------------------------------------------------------------
-- Stores. arrive_radius_m 200 (proposed), delivery_radius_km 20 (spec).
-- ---------------------------------------------------------------------
INSERT INTO store (id, name, address, lat, lng, tel, arrive_radius_m, delivery_radius_km) VALUES
  (1, '코스트코 대구점',         '대구광역시 북구 검단로 97 (산격동 1817)', 35.9063933, 128.6159164, '1899-9900', 200, 20),
  (2, '코스트코 대구혁신도시점', '대구광역시 동구 첨단로 10 (신서동 1187)', 35.8770503, 128.7307368, '1899-9900', 200, 20);

-- ---------------------------------------------------------------------
-- Pickup lockers (fictional). NFC tag payload: bigcart://pickup/{code}
--   A-xx: Daegu store, B-xx: Daegu Innovation City store
-- ---------------------------------------------------------------------
INSERT INTO pickup_locker (id, store_id, code, name, address, lat, lng, nfc_payload) VALUES
  (1, 1, 'A-01', '대구점 픽업존 A-01',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-01'),
  (2, 1, 'A-02', '대구점 픽업존 A-02',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-02'),
  (3, 1, 'A-03', '대구점 픽업존 A-03',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-03'),
  (4, 2, 'B-01', '대구혁신도시점 픽업존 B-01', '대구광역시 동구 첨단로 10 코스트코 대구혁신도시점 주차장 입구', 35.8770503, 128.7307368, 'bigcart://pickup/B-01'),
  (5, 2, 'B-02', '대구혁신도시점 픽업존 B-02', '대구광역시 동구 첨단로 10 코스트코 대구혁신도시점 주차장 입구', 35.8770503, 128.7307368, 'bigcart://pickup/B-02');

-- ---------------------------------------------------------------------
-- Demo accounts (.test domain is reserved and never routes to a real mailbox)
--   1 admin  : admin web (membership approve/reject)
--   2 민지   : demo customer (scenario "29세 민지의 토요일 장보기")
--   3 쇼퍼   : approved shopper
--   4 쇼퍼   : shopper waiting for approval (shows "인증 대기 중")
-- ---------------------------------------------------------------------
INSERT INTO users (id, email, password_hash, name, phone, role) VALUES
  (1, 'admin@bigcart.test',    '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '관리자', '010-0000-0000', 'ADMIN'),
  (2, 'minji@bigcart.test',    '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '김민지', '010-0000-0001', 'CUSTOMER'),
  (3, 'shopper1@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '이쇼퍼', '010-0000-0002', 'SHOPPER'),
  (4, 'shopper2@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '박대기', '010-0000-0003', 'SHOPPER');

-- Membership card photos: put demo images at these paths under server/uploads/ before the demo.
INSERT INTO shopper_membership (id, user_id, card_image_url, status, submitted_at, reviewed_at, reviewed_by) VALUES
  (1, 3, '/uploads/membership/demo-shopper1.jpg', 'APPROVED', '2026-12-10 10:00:00', '2026-12-10 11:00:00', 1),
  (2, 4, '/uploads/membership/demo-shopper2.jpg', 'PENDING',  '2026-12-11 09:00:00', NULL, NULL);
