-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): review_summary 의 옛 컬럼(pros, cons) 삭제. 두 파일 중 두 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_review_summary_features_cleanup.sql
-- 새 서버 배포가 끝난 것을 확인한 뒤에 실행한다. 먼저 실행하면 떠 있는 옛 서버가 후기가 5개 이상인 상품의 상세를 열지 못한다.
-- 두 번 실행하면 Can't DROP 'pros' 오류로 멈추고 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE review_summary
  DROP COLUMN pros,
  DROP COLUMN cons;
