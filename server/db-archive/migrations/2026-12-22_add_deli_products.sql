-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 빠져 있던 델리·정육·가공육 상품 10개(id 406~415) 추가
-- 값은 03_seed_product.sql 과 같다. 카탈로그 내용이 바뀌므로 catalog_version 도 1 올린다.
-- 운영 버전은 수령 완료 주문에 따라 서버가 매일 올릴 수 있어 고정 값 대신 지금 값에서 1 올린다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_add_deli_products.sql
-- 서버 배포와 순서 상관없다. 여러 번 실행해도 결과가 같다(상품이 이미 있으면 버전도 올리지 않는다).
-- =====================================================================

SET NAMES utf8mb4;

START TRANSACTION;

UPDATE app_setting
   SET setting_value = CAST(setting_value AS UNSIGNED) + 1
 WHERE setting_key = 'catalog_version'
   AND NOT EXISTS (SELECT 1 FROM product WHERE id = 406);

INSERT INTO product (id, name, category, zone, price, unit_desc, unit_price, unit_basis, image, tags) VALUES
  (406, '인디안치킨커리 1kg', '간편식', '냉장', 18490, '1kg', 1849, '100g', NULL, '델리,간편식,혼밥,반찬,홈파티'),
  (407, '아란치니 714g', '간편식', '냉장', 12845, '714g', 1799, '100g', NULL, '델리,간편식,간식,홈파티,안주'),
  (408, '양념 양갈비 숄더랙 (호주산) 1kg', '정육', '냉장', 42990, '1kg', 4299, '100g', NULL, '바베큐,캠핑,구이,고기,홈파티'),
  (409, '프라이드치킨 2마리', '간편식', '상온', 17970, '2마리', NULL, NULL, NULL, '델리,간편식,야식,안주,홈파티,단체'),
  (410, '포크립 (프랑스산) 1kg', '정육', '냉장', 25990, '1kg', 2599, '100g', NULL, '바베큐,캠핑,구이,고기,홈파티,안주'),
  (411, '로티세리 치킨 1마리', '간편식', '상온', 7490, '1마리', NULL, NULL, NULL, '델리,간편식,야식,홈파티,고단백,캠핑'),
  (412, '국내산 돈육 통삼겹살 1kg', '정육', '냉장', 23490, '1kg', 2349, '100g', NULL, '바베큐,캠핑,구이,고기,식재료'),
  (413, '양념 소불고기 (호주산) 1kg', '정육', '냉장', 14790, '1kg', 1479, '100g', NULL, '반찬,캠핑,구이,고기,명절'),
  (414, '쟌슨빌 스모크 소시지 396g x 2', '가공육', '냉장', 19990, '396g x 2', 252, '10g', NULL, '바베큐,캠핑,아침,도시락,안주'),
  (415, '미국산 초이스 꽃갈비살 로스 1kg', '정육', '냉장', 76900, '1kg', 7690, '100g', NULL, '바베큐,캠핑,구이,고기,홈파티,명절')
ON DUPLICATE KEY UPDATE id = product.id;

COMMIT;
