-- =====================================================================
-- BigCart 시드: 설정값, 매장, 시연 계정
-- 직접 작성한 파일 (생성 아님). 상품은 03_seed_product.sql 에 있다.
--
-- 이 폴더(server/db-seed)의 시드 SQL 은 로컬 DB 와 테스트 DB 에만 자동으로 들어간다(compose.yaml, MySqlTestcontainersConfig).
-- 서버 jar 와 운영 DB 초기화(compose.prod.yaml)에는 들어가지 않는다.
--
-- 매장 주소·전화번호: 코스트코코리아 매장 API
--   (https://www.costco.co.kr/rest/v2/korea/stores), 2026-12-11 확인.
-- 매장 좌표: 네이버지도에서 도로명주소(검단로 97, 첨단로 10)를 검색한 좌표, 2026-12-20 확인.
--   코스트코 API 의 대구점 좌표는 주소 위치에서 서쪽으로 196m 떨어져 도착 반경(200m)을 거의 다 썼다.
--   1899-9900 은 코스트코코리아 대표번호로 두 매장이 같이 쓴다.
--
-- 시연 계정은 모두 같은 시연용 비밀번호를 쓴다. 비밀번호는 저장소에 적지 않고 팀 내부에서 따로 공유한다.
--   (BCrypt $2a$, cost 10. 로컬·시연 전용)
-- 관리자 계정은 여기 두지 않는다. 서버가 뜰 때 환경 변수 BIGCART_ADMIN_EMAIL·BIGCART_ADMIN_PASSWORD 로 만든다
--   (admin/config/AdminAccountInitializer). 그래서 users.id 1 은 비어 있다.
-- =====================================================================

USE bigcart;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 설정값 (명세서 5. 금액 규칙). 값은 코드가 아니라 여기서 바꾼다.
-- catalog_version: 상품 데이터가 바뀔 때마다 올린다 (GET /api/catalog?version=)
--   인기도(total_order_count)는 수령 완료 때 바로 오르고, 버전은 새벽 4시 작업이 하루 한 번 올린다
-- ---------------------------------------------------------------------
INSERT INTO app_setting (setting_key, setting_value) VALUES
  ('fee_rate',        '0.10'),
  ('delivery_fee',    '3500'),
  ('surcharge_fee',   '4500'),
  ('surcharge_on',    'false'),
  ('catalog_version', '9');

-- ---------------------------------------------------------------------
-- 매장. arrive_radius_m 200 (제안값), delivery_radius_km 20 (명세서)
-- ---------------------------------------------------------------------
INSERT INTO store (id, name, address, lat, lng, tel, arrive_radius_m, delivery_radius_km) VALUES
  (1, '코스트코 대구점',         '대구광역시 북구 검단로 97 (산격동 1817)', 35.9063700, 128.6180920, '1899-9900', 200, 20),
  (2, '코스트코 대구혁신도시점', '대구광역시 동구 첨단로 10 (신서동 1187)', 35.8770050, 128.7307470, '1899-9900', 200, 20);

-- ---------------------------------------------------------------------
-- 시연 계정 (.test 도메인은 예약된 도메인이라 실제 메일함으로 가지 않는다)
--   2 민지   : 시연 고객 (시나리오 "29세 민지의 토요일 장보기")
--   3 쇼퍼   : 승인된 쇼퍼
--   4 쇼퍼   : 승인 대기 중인 쇼퍼 ("인증 대기 중" 화면)
-- ---------------------------------------------------------------------
INSERT INTO users (id, email, password_hash, name, phone, role) VALUES
  (2, 'minji@bigcart.test',    '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '김민지', '010-0000-0001', 'CUSTOMER'),
  (3, 'shopper1@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '이쇼퍼', '010-0000-0002', 'SHOPPER'),
  (4, 'shopper2@bigcart.test', '$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy', '박대기', '010-0000-0003', 'SHOPPER');

-- 회원권 사진: 시연 전에 server/uploads/ 아래 이 경로에 시연용 이미지를 넣어 둔다.
-- 승인된 회원권의 reviewed_by(심사한 관리자)는 비워 둔다. 시드에 관리자 계정이 없다.
INSERT INTO shopper_membership (id, user_id, card_image_url, status, submitted_at, reviewed_at, reviewed_by) VALUES
  (1, 3, '/uploads/membership/demo-shopper1.jpg', 'APPROVED', '2026-12-10 10:00:00', '2026-12-10 11:00:00', NULL),
  (2, 4, '/uploads/membership/demo-shopper2.jpg', 'PENDING',  '2026-12-11 09:00:00', NULL, NULL);
