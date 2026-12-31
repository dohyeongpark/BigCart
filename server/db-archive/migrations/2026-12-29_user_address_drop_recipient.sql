-- =====================================================================
-- 운영 DB 1회 변경 (2026-12-29): 배송지의 받는 사람 이름·전화번호 컬럼 삭제
-- 앱이 보낸 적이 없고 쇼퍼 화면에도 쓰이지 않아, 저장만 되던 개인정보를 받지 않기로 했다.
-- 기준 스키마(src/main/resources/db/01_schema.sql)에서는 이미 뺐다. 이미 떠 있는 운영 DB 는 이 파일로 맞춘다.
--
-- ** 이 변경이 들어간 서버를 배포한 "뒤에" 실행한다. **
-- 옛 서버의 배송지 SQL 은 이 두 컬럼을 읽고 쓴다. 배포 전에 지우면 배송지 조회·추가·수정이 모두 500 이 된다.
-- 새 서버는 두 컬럼을 쓰지 않으므로, 배포한 뒤 이 SQL 을 실행하기 전까지는 컬럼이 남아 있어도 그대로 돈다.
-- 실행한 뒤에는 옛 서버로 되돌릴 수 없다(되돌리려면 컬럼을 다시 만들어야 한다).
--
-- 실행 전 확인(값이 들어 있는 행 수. 앱은 보낸 적이 없어 0 일 것이다. 0 이 아니면 지워도 되는 값인지 먼저 본다):
--   SELECT COUNT(*) FROM user_address WHERE recipient_name IS NOT NULL OR recipient_phone IS NOT NULL;
-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
--             sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-migration/2026-12-29_user_address_drop_recipient.sql
-- 두 번 실행하면 오류가 나니 한 번만 실행한다.
-- =====================================================================

SET NAMES utf8mb4;

ALTER TABLE user_address
  DROP COLUMN recipient_name,
  DROP COLUMN recipient_phone;
