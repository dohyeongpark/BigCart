-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-18): 카탈로그 스냅샷에 imageUrl 이 추가돼 catalog_version 을 8로 올린다
-- 이미 카탈로그를 캐시한 앱이 304 대신 새 스냅샷(사진 주소 포함)을 받게 하려는 것이다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-18_catalog_image_url.sql
-- 서버를 배포한 뒤에 실행한다(먼저 올리면 옛 서버가 사진 없는 스냅샷을 새 버전으로 내준다). 여러 번 실행해도 결과가 같다.
-- =====================================================================

SET NAMES utf8mb4;

UPDATE app_setting
   SET setting_value = '8'
 WHERE setting_key = 'catalog_version'
   AND CAST(setting_value AS UNSIGNED) < 8;
