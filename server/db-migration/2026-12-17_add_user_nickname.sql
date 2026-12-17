-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-17): 회원 닉네임 컬럼 추가 (중복 불가, 기존 회원은 NULL)
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-17_add_user_nickname.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다. 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

-- NULL 은 UNIQUE 키에서 여러 개 허용되므로 기존 회원은 닉네임 없이 그대로 둔다.
ALTER TABLE users
  ADD COLUMN nickname VARCHAR(20) NULL COMMENT '앞뒤 공백을 뺀 2~20자. 없으면 후기 작성자를 가린 이름으로 보여준다' AFTER name,
  ADD UNIQUE KEY uk_users_nickname (nickname);
