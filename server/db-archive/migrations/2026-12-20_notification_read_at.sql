-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-20): 알림 읽은 시각 컬럼 추가 (SCRUM-69, 기존 알림은 NULL = 안 읽음)
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-20_notification_read_at.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버가 read_at 을 읽고 쓴다).
-- 두 번 실행하면 Duplicate column 오류가 나지만 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE notification
  ADD COLUMN read_at DATETIME NULL COMMENT '읽은 시각. NULL 이면 안 읽음' AFTER created_at;
