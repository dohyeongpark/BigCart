-- A02 후기 요약: 다시 만들기 표시·실패 기록(review_summary_state)과 하루 호출 수(review_summary_daily_call).
-- 표 두 개를 새로 만들기만 한다. 옛 서버는 이 표를 쓰지 않으므로 새 서버를 배포하기 전에 실행한다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-30_review_summary_state.sql
-- 한 번만 실행한다(두 번째는 "Table already exists" 로 멈춘다).

CREATE TABLE review_summary_state (
  product_id     BIGINT   NOT NULL,
  change_seq     BIGINT   NOT NULL DEFAULT 0 COMMENT '후기가 고쳐지거나 지워질 때마다 1 씩 오른다',
  summarized_seq BIGINT   NOT NULL DEFAULT 0 COMMENT '저장된 요약이 반영한 change_seq. change_seq 가 더 크면 다시 만든다',
  fail_count     INT      NOT NULL DEFAULT 0 COMMENT '연속 실패 수. 성공하면 0',
  failed_at      DATETIME NULL     COMMENT '마지막으로 실패한 시각',
  retry_after    DATETIME NULL     COMMENT '이 시각 전에는 이 상품의 요약을 다시 만들지 않는다',
  PRIMARY KEY (product_id),
  CONSTRAINT fk_summary_state_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE review_summary_daily_call (
  call_date  DATE NOT NULL,
  call_count INT  NOT NULL DEFAULT 0,
  PRIMARY KEY (call_date)
) ENGINE=InnoDB;
