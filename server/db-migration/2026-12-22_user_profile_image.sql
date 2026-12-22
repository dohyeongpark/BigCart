-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 회원 프로필 사진 컬럼 추가 (기존 회원은 NULL)
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_user_profile_image.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버는 로그인과 후기 목록에서도 이 컬럼을 읽는다).
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN profile_image_url VARCHAR(500) NULL COMMENT '프로필 사진 경로(/uploads/profile/파일명). 없으면 NULL' AFTER nickname;
