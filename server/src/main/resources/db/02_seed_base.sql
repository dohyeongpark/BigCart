-- =====================================================================
-- BigCart 시드: 설정값, 매장, 픽업 보관함, 시연 계정
-- 직접 작성한 파일 (생성 아님). 상품은 03_seed_product.sql 에 있다.
--
-- 매장 주소·좌표·전화번호: 코스트코코리아 매장 API
--   (https://www.costco.co.kr/rest/v2/korea/stores), 2026-12-11 확인.
--   1899-9900 은 코스트코코리아 대표번호로 두 매장이 같이 쓴다.
-- 픽업 보관함은 시연용 가상 데이터이고, 각 매장 좌표에 둔다.
--
-- 시연 계정은 모두 같은 시연용 비밀번호를 쓴다. 비밀번호는 저장소에 적지 않고 팀 내부에서 따로 공유한다.
--   (BCrypt $2a$, cost 10. 로컬·시연 전용)
-- =====================================================================

USE bigcart;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 설정값 (명세서 5. 금액 규칙). 값은 코드가 아니라 여기서 바꾼다.
-- catalog_version: 상품 데이터가 바뀔 때마다 올린다 (GET /api/catalog?version=)
-- ---------------------------------------------------------------------
INSERT INTO app_setting (setting_key, setting_value) VALUES
  ('fee_rate',        '0.10'),
  ('delivery_fee',    '3500'),
  ('surcharge_fee',   '4500'),
  ('surcharge_on',    'false'),
  ('catalog_version', '5');

-- ---------------------------------------------------------------------
-- 매장. arrive_radius_m 200 (제안값), delivery_radius_km 20 (명세서)
-- ---------------------------------------------------------------------
INSERT INTO store (id, name, address, lat, lng, tel, arrive_radius_m, delivery_radius_km) VALUES
  (1, '코스트코 대구점',         '대구광역시 북구 검단로 97 (산격동 1817)', 35.9063933, 128.6159164, '1899-9900', 200, 20),
  (2, '코스트코 대구혁신도시점', '대구광역시 동구 첨단로 10 (신서동 1187)', 35.8770503, 128.7307368, '1899-9900', 200, 20);

-- ---------------------------------------------------------------------
-- 픽업 보관함 (가상). NFC 태그 값: bigcart://pickup/{code}
--   A-xx: 대구점, B-xx: 대구혁신도시점
-- ---------------------------------------------------------------------
INSERT INTO pickup_locker (id, store_id, code, name, address, lat, lng, nfc_payload) VALUES
  (1, 1, 'A-01', '대구점 픽업존 A-01',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-01'),
  (2, 1, 'A-02', '대구점 픽업존 A-02',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-02'),
  (3, 1, 'A-03', '대구점 픽업존 A-03',         '대구광역시 북구 검단로 97 코스트코 대구점 주차장 입구', 35.9063933, 128.6159164, 'bigcart://pickup/A-03'),
  (4, 2, 'B-01', '대구혁신도시점 픽업존 B-01', '대구광역시 동구 첨단로 10 코스트코 대구혁신도시점 주차장 입구', 35.8770503, 128.7307368, 'bigcart://pickup/B-01'),
  (5, 2, 'B-02', '대구혁신도시점 픽업존 B-02', '대구광역시 동구 첨단로 10 코스트코 대구혁신도시점 주차장 입구', 35.8770503, 128.7307368, 'bigcart://pickup/B-02');

-- ---------------------------------------------------------------------
-- 시연 계정 (.test 도메인은 예약된 도메인이라 실제 메일함으로 가지 않는다)
--   1 관리자 : 관리자 웹 (회원권 승인·반려)
--   2 민지   : 시연 고객 (시나리오 "29세 민지의 토요일 장보기")
--   3 쇼퍼   : 승인된 쇼퍼
--   4 쇼퍼   : 승인 대기 중인 쇼퍼 ("인증 대기 중" 화면)
-- ---------------------------------------------------------------------
INSERT INTO users (id, email, password_hash, name, phone, role) VALUES
  (1, 'admin@bigcart.test',    '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '관리자', '010-0000-0000', 'ADMIN'),
  (2, 'minji@bigcart.test',    '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '김민지', '010-0000-0001', 'CUSTOMER'),
  (3, 'shopper1@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '이쇼퍼', '010-0000-0002', 'SHOPPER'),
  (4, 'shopper2@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '박대기', '010-0000-0003', 'SHOPPER');

-- 회원권 사진: 시연 전에 server/uploads/ 아래 이 경로에 시연용 이미지를 넣어 둔다.
INSERT INTO shopper_membership (id, user_id, card_image_url, status, submitted_at, reviewed_at, reviewed_by) VALUES
  (1, 3, '/uploads/membership/demo-shopper1.jpg', 'APPROVED', '2026-12-10 10:00:00', '2026-12-10 11:00:00', 1),
  (2, 4, '/uploads/membership/demo-shopper2.jpg', 'PENDING',  '2026-12-11 09:00:00', NULL, NULL);
