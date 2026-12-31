-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 소분 구매 때 묶음을 나누는 낱개 수 컬럼 추가 (NULL = 소분할 수 없는 상품)
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_product_share_unit_count.sql
-- 소분 구매 API 가 들어간 서버를 배포하기 전에 먼저 실행한다. 지금 떠 있는 서버는 이 컬럼을 쓰지 않아 먼저 실행해도 된다.
-- 두 번 실행하면 Duplicate check constraint name 오류가 나지만 바뀌는 것은 없다.
-- 값은 scripts/seed/products.csv 의 share_unit_count 와 같다. 라면 10, 즉석밥 12, 생수·탄산수 5, 참치·스팸 9, 모두 36개.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE product
  ADD COLUMN share_unit_count INT NULL COMMENT '소분 구매 때 묶음을 나누는 낱개 수. 예: 120g x 30개 → 30. NULL 이면 소분할 수 없는 상품' AFTER unit_basis,
  ADD CONSTRAINT ck_product_share_unit CHECK (share_unit_count IS NULL OR share_unit_count >= 2);

UPDATE product SET share_unit_count = 6 WHERE id IN (25, 354, 390);
UPDATE product SET share_unit_count = 8 WHERE id IN (119, 137);
UPDATE product SET share_unit_count = 10 WHERE id IN (134, 138, 140, 141, 143);
UPDATE product SET share_unit_count = 12 WHERE id IN (117, 122, 132, 135, 136);
UPDATE product SET share_unit_count = 16 WHERE id IN (129);
UPDATE product SET share_unit_count = 18 WHERE id IN (114, 118, 121, 123, 127, 357);
UPDATE product SET share_unit_count = 20 WHERE id IN (128, 131);
UPDATE product SET share_unit_count = 24 WHERE id IN (28, 31, 82);
UPDATE product SET share_unit_count = 30 WHERE id IN (83, 120, 124, 125, 126, 130);
UPDATE product SET share_unit_count = 32 WHERE id IN (133);
UPDATE product SET share_unit_count = 36 WHERE id IN (115, 116);
