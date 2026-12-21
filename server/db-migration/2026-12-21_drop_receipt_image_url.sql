-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-21): 영수증 사진 컬럼 삭제
-- 서버는 영수증 사진을 받지 않고 기기가 계산한 요약 숫자만 기록한다.
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-21_drop_receipt_image_url.sql
-- 이 변경이 들어간 새 서버를 배포한 뒤에 실행한다(옛 서버가 이 컬럼을 읽는다). 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- 이미 올라간 영수증 사진 파일은 uploads 볼륨의 receipt 폴더에 남는다. 더는 내려주지 않으니 필요 없으면 직접 지운다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE orders DROP COLUMN receipt_image_url;
