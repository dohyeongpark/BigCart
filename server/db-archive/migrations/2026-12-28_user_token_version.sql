-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-28): 로그인 토큰 버전 컬럼 추가 (기존 회원은 0)
-- 비밀번호를 바꾸면 이 값이 1 오르고, 서버는 그보다 낮은 버전으로 발급한 로그인 토큰(JWT)을 받지 않는다.
-- 이 컬럼이 생기기 전에 발급한 토큰은 버전 0 으로 보므로, 실행한 뒤에도 기존 로그인은 그대로 유지된다.
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-28_user_token_version.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버는 로그인이 필요한 모든 요청에서 이 컬럼을 읽는다).
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN token_version INT NOT NULL DEFAULT 0
    COMMENT '비밀번호를 바꿀 때마다 1 오른다. 로그인 토큰(JWT)의 ver 가 이 값과 다르면 받지 않는다' AFTER password_hash;
