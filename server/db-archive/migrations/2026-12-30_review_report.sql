-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-30): 후기 신고와 관리자 삭제
-- 1) review_report: 회원이 후기를 신고한 기록. 후기가 지워지면 함께 지워진다.
-- 2) review_removal: 관리자가 지운 후기의 글·별점과 삭제 사유.
-- 3) notification.type 에 REVIEW_REMOVED 를 더한다(관리자가 후기를 지우면 작성자에게 보내는 알림).
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-30_review_report.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버는 신고를 받으면 review_report 에 쓰고,
-- 후기를 지우면 REVIEW_REMOVED 알림을 넣는다).
-- 표 두 개를 더하고 알림 종류 하나를 더 허용할 뿐이라, 실행한 뒤에도 지금 돌고 있는 서버는 그대로 동작한다.
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE review_report (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  review_id   BIGINT       NOT NULL,
  reporter_id BIGINT       NOT NULL COMMENT '신고한 회원 users.id',
  reason      VARCHAR(20)  NOT NULL,
  detail      VARCHAR(200) NULL COMMENT '신고한 사람이 적은 한 줄 설명. 사유가 OTHER 면 꼭 있다',
  status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  resolved_at DATETIME     NULL COMMENT '관리자가 기각한 시각',
  resolved_by BIGINT       NULL COMMENT '기각한 관리자 users.id',
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_report_once (review_id, reporter_id),
  KEY idx_review_report_reporter (reporter_id, created_at),
  KEY idx_review_report_status (status, review_id),
  CONSTRAINT fk_review_report_review   FOREIGN KEY (review_id)   REFERENCES review (id) ON DELETE CASCADE,
  CONSTRAINT fk_review_report_reporter FOREIGN KEY (reporter_id) REFERENCES users (id),
  CONSTRAINT fk_review_report_resolver FOREIGN KEY (resolved_by) REFERENCES users (id),
  CONSTRAINT ck_review_report_reason CHECK (reason IN
    ('SPAM', 'ABUSE', 'PRIVACY', 'IRRELEVANT', 'FALSE_INFO', 'OTHER')),
  CONSTRAINT ck_review_report_status CHECK (status IN ('OPEN', 'DISMISSED'))
) ENGINE=InnoDB;

CREATE TABLE review_removal (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  review_id         BIGINT        NOT NULL COMMENT '지워진 후기의 번호',
  product_id        BIGINT        NOT NULL,
  user_id           BIGINT        NOT NULL COMMENT '후기 작성자 users.id',
  rating            TINYINT       NOT NULL,
  content           VARCHAR(1000) NOT NULL COMMENT '지울 때의 후기 글',
  review_created_at DATETIME      NOT NULL,
  report_count      INT           NOT NULL COMMENT '지울 때 처리하지 않은 신고 수',
  reason            VARCHAR(200)  NOT NULL COMMENT '삭제 사유. 작성자 알림에도 들어간다',
  removed_by        BIGINT        NOT NULL COMMENT '지운 관리자 users.id',
  removed_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_removal_review (review_id),
  KEY idx_review_removal_user (user_id),
  CONSTRAINT fk_review_removal_product FOREIGN KEY (product_id) REFERENCES product (id),
  CONSTRAINT fk_review_removal_user    FOREIGN KEY (user_id)    REFERENCES users (id),
  CONSTRAINT fk_review_removal_admin   FOREIGN KEY (removed_by) REFERENCES users (id)
) ENGINE=InnoDB;

ALTER TABLE notification
  DROP CHECK ck_notification_type,
  ADD CONSTRAINT ck_notification_type CHECK (type IN
    ('STATUS_CHANGED', 'ITEM_PICKED', 'ITEM_SOLD_OUT', 'AUTO_CANCELED', 'STORE_ARRIVED', 'MEMBERSHIP_RESULT',
     'REVIEW_REMOVED'));
