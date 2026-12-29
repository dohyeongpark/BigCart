-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-29): 회원권 만료 전 갱신과 승인 취소용 컬럼 추가
-- valid_until: 승인이 유효한 마지막 날. 갱신을 승인하면 "기존 만료일과 승인일 중 늦은 날 + 1년"을 넣는다.
--   이 컬럼이 비어 있는 기존 승인 행은 지금처럼 reviewed_at 날짜 + 1년으로 계산하므로 값을 채우지 않아도 된다.
-- revoke_*: 관리자가 승인을 취소하면 사유·시각·관리자·효력일을 넣는다. 효력일 전에 되돌리면 다시 비운다.
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-29_membership_renewal_revoke.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다(새 서버는 회원권을 읽을 때마다 이 컬럼들을 읽는다).
-- 컬럼만 더하므로 실행한 뒤에도 지금 돌고 있는 서버는 그대로 동작한다.
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE shopper_membership
  ADD COLUMN valid_until DATE NULL
    COMMENT '승인이 유효한 마지막 날. 비어 있는 승인 행은 reviewed_at 날짜 + 1년으로 본다' AFTER reviewed_by,
  ADD COLUMN revoke_reason VARCHAR(255) NULL COMMENT '승인 취소 사유' AFTER valid_until,
  ADD COLUMN revoked_at DATETIME NULL COMMENT '관리자가 승인 취소를 누른 시각' AFTER revoke_reason,
  ADD COLUMN revoked_by BIGINT NULL COMMENT '승인을 취소한 관리자 users.id' AFTER revoked_at,
  ADD COLUMN revoke_effective_on DATE NULL
    COMMENT '승인 취소의 효력이 생기는 날. 이날부터 새 주문을 받을 수 없다' AFTER revoked_by,
  ADD CONSTRAINT fk_membership_revoker FOREIGN KEY (revoked_by) REFERENCES users (id);
