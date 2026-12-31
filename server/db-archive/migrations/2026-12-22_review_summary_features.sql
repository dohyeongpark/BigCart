-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 후기 요약을 장점·아쉬운 점 대신 제품 특징(features)으로 저장. 두 파일 중 첫 번째.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_review_summary_features.sql
-- 요약에 제품 특징을 쓰는 서버를 배포하기 전에 실행한다. 새 서버는 상품 상세를 읽을 때부터 features 를 쓴다.
-- review_summary 는 캐시라 옛 모양의 요약은 모두 지운다. 새 서버가 상품 상세를 열 때 다시 만든다.
-- 배포 전까지 떠 있는 옛 서버에서는 상품 상세가 그대로 열리고 요약 카드만 비어 있다. 옛 서버가 만든 요약은
-- features 값이 없어 저장에 실패하므로 옛 모양의 행은 다시 생기지 않는다. 옛 컬럼(pros, cons)은 옛 서버가 읽어서 남긴다.
-- 그동안 옛 서버는 상품 상세를 열 때마다 요약 모델(GMS)을 다시 부르니, 실행한 뒤 바로 배포한다.
-- 배포가 끝나면 2026-12-22_review_summary_features_cleanup.sql 을 실행한다.
-- 두 번 실행하면 Duplicate column name 'features' 오류로 멈추고 바뀌거나 지워지는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE review_summary
  ADD COLUMN features VARCHAR(200) NOT NULL COMMENT '제품 특징 두 문장, 줄바꿈으로 구분' AFTER product_id,
  MODIFY COLUMN pros VARCHAR(100) NULL,
  MODIFY COLUMN cons VARCHAR(100) NULL;

DELETE FROM review_summary;
