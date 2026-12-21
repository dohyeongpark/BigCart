-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-21): 상품 설명·상품정보제공 고시 테이블 추가 (SCRUM-101)
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 순서
--   1. 이 파일을 실행한다 (새 서버가 상품 상세에서 두 테이블을 읽는다):
--      docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--        sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-21_product_detail.sql
--   2. 서버를 배포한다.
--   3. 내용을 넣는다 (두 테이블을 비우고 다시 넣는다):
--      docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--        sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < src/main/resources/db/06_seed_product_detail.sql
-- 두 파일 모두 여러 번 실행해도 결과가 같다. 표 정의는 01_schema.sql 의 13, 14 절과 같다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS product_description (
  product_id BIGINT NOT NULL,
  content    TEXT   NOT NULL,
  PRIMARY KEY (product_id),
  CONSTRAINT fk_description_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS product_notice (
  product_id BIGINT       NOT NULL,
  seq        SMALLINT     NOT NULL COMMENT '표시 순서, 1부터',
  name       VARCHAR(100) NOT NULL COMMENT '항목 이름. 예: 원산지',
  value      TEXT         NOT NULL,
  PRIMARY KEY (product_id, seq),
  CONSTRAINT fk_notice_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;
