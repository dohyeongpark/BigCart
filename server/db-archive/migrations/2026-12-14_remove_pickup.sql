-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-14): 픽업 수령 제거, 요청 사항·배달 사진 컬럼 추가
-- src/main/resources/db 의 초기화 스크립트는 볼륨이 비었을 때만 돌기 때문에, 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-14_remove_pickup.sql
-- 이 변경이 들어간 서버를 배포하기 전에 먼저 실행한다. 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

-- 픽업 주문이 남아 있으면 진행하지 않는다(문 앞 배송 컬럼이 NOT NULL 이 된다).
SELECT COUNT(*) AS pickup_orders FROM orders WHERE receive_type = 'PICKUP';

ALTER TABLE orders
  DROP FOREIGN KEY fk_orders_locker,
  DROP CHECK ck_orders_receive_target,
  DROP CHECK ck_orders_receive_type;

ALTER TABLE orders
  DROP COLUMN receive_type,
  DROP COLUMN locker_id,
  MODIFY address     VARCHAR(255)  NOT NULL COMMENT '문 앞 배송 주소 (수령 방식은 문 앞 배송 하나)',
  MODIFY address_lat DECIMAL(10,7) NOT NULL,
  MODIFY address_lng DECIMAL(10,7) NOT NULL,
  ADD COLUMN request_note       VARCHAR(255) NULL COMMENT '고객 요청 사항 (쇼퍼 화면에 표시)' AFTER address_lng,
  ADD COLUMN delivery_photo_url VARCHAR(500) NULL COMMENT '문 앞 배달 완료 사진' AFTER receipt_match_count;

DROP TABLE pickup_locker;
