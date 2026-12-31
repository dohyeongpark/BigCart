-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-30): 알림 보관 기간 정리가 쓰는 인덱스 추가
-- 새벽 정리 작업(NotificationCleanupScheduler)이 만든 지 90일이 넘은 알림을 created_at 으로 찾아 오래된 것부터 지운다.
-- 지금 있는 인덱스 idx_notification_user (user_id, created_at) 는 회원을 모르면 쓸 수 없어, 이 인덱스가 없으면 표 전체를 읽는다.
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-30_notification_created_index.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다. 인덱스를 더하기만 하므로 지금 돌고 있는 서버는 그대로 동작한다.
-- (실행하지 않고 배포해도 서버는 돈다. 정리 작업이 표 전체를 읽어 느릴 뿐이다.)
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

ALTER TABLE notification
  ADD INDEX idx_notification_created (created_at);
