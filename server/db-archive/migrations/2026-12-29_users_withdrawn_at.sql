-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-29): 회원 탈퇴 시각 컬럼 추가 (기존 회원은 NULL = 탈퇴하지 않음)
-- 회원이 탈퇴하면 users 행은 남기고(주문·후기·이력이 회원을 참조한다) 개인정보를 비운 뒤 이 컬럼에 탈퇴한 시각을 남긴다.
-- 서버는 이 값이 있는 회원을 없는 계정처럼 다룬다(로그인, 아이디 찾기, 비밀번호 재설정, 로그인 토큰 확인).
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-29_users_withdrawn_at.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버는 로그인이 필요한 모든 요청에서 이 컬럼을 읽는다).
-- 지금 돌고 있는 서버는 이 컬럼을 읽지 않으므로 먼저 실행해도 그대로 동작한다.
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN withdrawn_at DATETIME NULL
    COMMENT '탈퇴한 시각. NULL 이면 탈퇴하지 않은 회원. 탈퇴하면 행은 남기고 개인정보를 비운다(이메일은 withdrawn-회원번호, 이름은 탈퇴한 회원)' AFTER updated_at;
