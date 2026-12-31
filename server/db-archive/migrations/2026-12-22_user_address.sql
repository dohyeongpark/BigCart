-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-22): 회원별 배송지 테이블 추가
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-22_user_address.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버가 user_address 를 읽고 쓴다).
-- IF NOT EXISTS 라 두 번 실행해도 바뀌는 것은 없다.
-- =====================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS user_address (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  user_id         BIGINT       NOT NULL,
  label           VARCHAR(20)  NOT NULL COMMENT '배송지 이름. 예: 집, 직장',
  zonecode        CHAR(5)      NOT NULL COMMENT '우편번호',
  road_address    VARCHAR(150) NOT NULL,
  detail          VARCHAR(100) NOT NULL DEFAULT '' COMMENT '상세 주소. 없으면 빈 문자열',
  recipient_name  VARCHAR(50)  NULL     COMMENT '받는 사람. NULL 이면 입력하지 않음',
  recipient_phone VARCHAR(20)  NULL,
  is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user_address_user (user_id),
  UNIQUE KEY uk_user_address_default ((IF(is_default, user_id, NULL))),
  CONSTRAINT fk_user_address_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;
