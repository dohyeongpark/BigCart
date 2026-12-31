-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-20): 두 매장 좌표를 네이버지도 도로명주소 좌표로 고친다
-- 대구점 좌표(코스트코 매장 API 값)가 주소(검단로 97) 위치에서 서쪽으로 196m 떨어져 있었다.
-- 도착 반경 200m 를 거의 다 써서, 매장 동쪽에서는 장보기 시작이 NOT_AT_STORE 로 막힐 수 있었다.
-- 대구혁신도시점(첨단로 10)은 5m 차이지만 같은 기준으로 맞춘다. 값은 02_seed_base.sql 과 같다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-20_store_coordinates.sql
-- 서버 코드는 좌표를 DB 에서 그때그때 읽으므로 배포 전후 아무 때나 실행해도 된다. 여러 번 실행해도 결과가 같다.
-- =====================================================================

SET NAMES utf8mb4;

-- 코스트코 대구점 (대구 북구 검단로 97)
UPDATE store SET lat = 35.9063700, lng = 128.6180920 WHERE id = 1;

-- 코스트코 대구혁신도시점 (대구 동구 첨단로 10)
UPDATE store SET lat = 35.8770050, lng = 128.7307470 WHERE id = 2;
