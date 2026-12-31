-- =====================================================================
-- BigCart Flyway V1: current full schema (MySQL 8.4)
-- Fresh databases run this migration on application startup.
-- Existing production databases are baselined at version 1 and do not re-run it.
-- Equivalent to the retired src/main/resources/db/01_schema.sql (CREATE DATABASE / USE removed).
-- Amounts are integer KRW (INT); coordinates are DECIMAL(10,7).
-- =====================================================================

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 코드 수정 없이 바꿀 수 있는 설정값
--    키: fee_rate, delivery_fee, surcharge_fee, surcharge_on, catalog_version
-- ---------------------------------------------------------------------
CREATE TABLE app_setting (
  setting_key   VARCHAR(50)  NOT NULL,
  setting_value VARCHAR(500) NOT NULL,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (setting_key)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 2. 회원 (고객, 쇼퍼, 관리자)
-- ---------------------------------------------------------------------
CREATE TABLE users (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  email         VARCHAR(100) NOT NULL,
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 해시',
  token_version INT          NOT NULL DEFAULT 0 COMMENT '비밀번호를 바꿀 때마다 1 오른다. 로그인 토큰(JWT)의 ver 가 이 값과 다르면 받지 않는다',
  name          VARCHAR(50)  NOT NULL,
  nickname      VARCHAR(20)  NULL COMMENT '앞뒤 공백을 뺀 2~20자. 없으면 후기 작성자를 가린 이름으로 보여준다',
  profile_image_url VARCHAR(500) NULL COMMENT '프로필 사진 경로(/uploads/profile/파일명). 없으면 NULL',
  phone         VARCHAR(20)  NOT NULL,
  role          VARCHAR(20)  NOT NULL,
  stamp_count   INT          NOT NULL DEFAULT 0,
  fcm_token     VARCHAR(255) NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  withdrawn_at  DATETIME     NULL COMMENT '탈퇴한 시각. NULL 이면 탈퇴하지 않은 회원. 탈퇴하면 행은 남기고 개인정보를 비운다(이메일은 withdrawn-회원번호, 이름은 탈퇴한 회원)',
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_email (email),
  UNIQUE KEY uk_users_nickname (nickname),
  CONSTRAINT ck_users_role CHECK (role IN ('CUSTOMER', 'SHOPPER', 'ADMIN')),
  CONSTRAINT ck_users_stamp CHECK (stamp_count >= 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 3. 쇼퍼 회원권 사진 심사 (제출할 때마다 한 행. 가장 최근 승인 행이 지금 회원권, 가장 최근 행이 지금 심사)
-- ---------------------------------------------------------------------
CREATE TABLE shopper_membership (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  user_id        BIGINT       NOT NULL,
  card_image_url VARCHAR(500) NOT NULL,
  status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  reject_reason  VARCHAR(255) NULL,
  submitted_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  reviewed_at    DATETIME     NULL,
  reviewed_by    BIGINT       NULL COMMENT '심사한 관리자 users.id',
  valid_until    DATE         NULL COMMENT '승인이 유효한 마지막 날. 비어 있는 승인 행은 reviewed_at 날짜 + 1년으로 본다',
  revoke_reason  VARCHAR(255) NULL COMMENT '승인 취소 사유',
  revoked_at     DATETIME     NULL COMMENT '관리자가 승인 취소를 누른 시각',
  revoked_by     BIGINT       NULL COMMENT '승인을 취소한 관리자 users.id',
  revoke_effective_on DATE    NULL COMMENT '승인 취소의 효력이 생기는 날. 이날부터 새 주문을 받을 수 없다',
  PRIMARY KEY (id),
  KEY idx_membership_user (user_id, id),
  KEY idx_membership_status (status, submitted_at),
  CONSTRAINT fk_membership_user     FOREIGN KEY (user_id)     REFERENCES users (id),
  CONSTRAINT fk_membership_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
  CONSTRAINT fk_membership_revoker  FOREIGN KEY (revoked_by)  REFERENCES users (id),
  CONSTRAINT ck_membership_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 4. 매장 (코스트코 대구점, 대구혁신도시점). 상품은 두 매장 공통
-- ---------------------------------------------------------------------
CREATE TABLE store (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  name               VARCHAR(50)   NOT NULL,
  address            VARCHAR(255)  NOT NULL,
  lat                DECIMAL(10,7) NOT NULL,
  lng                DECIMAL(10,7) NOT NULL,
  tel                VARCHAR(20)   NULL,
  arrive_radius_m    INT           NOT NULL DEFAULT 200,
  delivery_radius_km INT           NOT NULL DEFAULT 20,
  PRIMARY KEY (id),
  CONSTRAINT ck_store_radius CHECK (arrive_radius_m > 0 AND delivery_radius_km > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 5. 상품 (두 매장 공통. zone 은 쇼퍼 화면에서 상품을 구역별로 묶는 값)
-- ---------------------------------------------------------------------
CREATE TABLE product (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  name              VARCHAR(100) NOT NULL,
  category          VARCHAR(30)  NOT NULL,
  zone              VARCHAR(30)  NOT NULL COMMENT '매장 구역: 상온, 냉장, 냉동',
  price             INT          NOT NULL,
  unit_desc         VARCHAR(50)  NOT NULL COMMENT '포장 용량. 예: 1.13kg, 500ml x 40',
  unit_price        INT          NULL     COMMENT 'unit_basis 당 가격',
  unit_basis        VARCHAR(20)  NULL     COMMENT '단위 가격 기준. 예: 100g, 1L, 1ea',
  share_unit_count  INT          NULL     COMMENT '소분 구매 때 묶음을 나누는 낱개 수. 예: 120g x 30개 → 30. NULL 이면 소분할 수 없는 상품',
  image             VARCHAR(500) NULL,
  tags              VARCHAR(500) NULL     COMMENT '온디바이스 검색용 태그 (쉼표로 구분)',
  total_order_count INT          NOT NULL DEFAULT 0,
  rating_avg        DECIMAL(2,1) NOT NULL DEFAULT 0.0,
  review_count      INT          NOT NULL DEFAULT 0,
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_product_category (category),
  KEY idx_product_popular (total_order_count),
  CONSTRAINT ck_product_price  CHECK (price > 0),
  CONSTRAINT ck_product_counts CHECK (total_order_count >= 0 AND review_count >= 0),
  CONSTRAINT ck_product_rating CHECK (rating_avg BETWEEN 0 AND 5),
  CONSTRAINT ck_product_share_unit CHECK (share_unit_count IS NULL OR share_unit_count >= 2)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 6. 소분 구매 방 (상품 한 묶음을 여러 고객이 낱개로 나눠 산다)
--    상태: OPEN(모집 중) -> FULL(다 참), 또는 CANCELED(삭제, 마감까지 안 참, 쇼퍼 없음, 품절)
--    가격과 낱개 수는 방을 만든 때의 값을 복사한다. 모인 수량과 참여 인원은 저장하지 않고
--    취소되지 않은 orders 에서 센다(이 행을 잠근 동안에는 바뀌지 않는다).
-- ---------------------------------------------------------------------
CREATE TABLE split_room (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  store_id      BIGINT      NOT NULL,
  host_id       BIGINT      NOT NULL COMMENT '방장(방을 만든 고객)',
  title         VARCHAR(30) NOT NULL,
  status        VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  delivery_date DATE        NOT NULL COMMENT '배송하는 토요일',
  closes_at     DATETIME    NOT NULL COMMENT '모집 마감. 배송일 0시(금요일 밤 12시)',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_split_room_status (status, delivery_date),
  CONSTRAINT fk_split_room_store   FOREIGN KEY (store_id)   REFERENCES store (id),
  CONSTRAINT fk_split_room_host    FOREIGN KEY (host_id)    REFERENCES users (id),
  CONSTRAINT ck_split_room_status  CHECK (status IN ('OPEN', 'FULL', 'CANCELED'))
) ENGINE=InnoDB;

-- 소분 방이 나누는 상품. 방 하나에 여러 개이고, 모두 낱개 수만큼 모여야 방이 다 찬다.
CREATE TABLE split_room_product (
  id            BIGINT NOT NULL AUTO_INCREMENT COMMENT '방장이 고른 순서',
  split_room_id BIGINT NOT NULL,
  product_id    BIGINT NOT NULL,
  bundle_price  INT    NOT NULL COMMENT '방을 만든 때의 묶음 가격',
  bundle_count  INT    NOT NULL COMMENT '방을 만든 때의 product.share_unit_count',
  unit_price    INT    NOT NULL COMMENT '묶음 가격 ÷ 낱개 수, 100원 단위로 올림',
  PRIMARY KEY (id),
  UNIQUE KEY uk_split_room_product (split_room_id, product_id),
  CONSTRAINT fk_split_room_product_room    FOREIGN KEY (split_room_id) REFERENCES split_room (id),
  CONSTRAINT fk_split_room_product_product FOREIGN KEY (product_id)    REFERENCES product (id),
  CONSTRAINT ck_split_room_product_amounts CHECK (bundle_count >= 2 AND bundle_price > 0 AND unit_price > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 7. 주문
--    상태: PLACED -> ASSIGNED -> SHOPPING -> PAID -> DELIVERING -> COMPLETED, 또는 CANCELED
--    fee_rate / discount_rate / surcharge_applied 는 주문 시점 값을 복사해 둔다.
-- ---------------------------------------------------------------------
CREATE TABLE orders (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  customer_id         BIGINT        NOT NULL,
  shopper_id          BIGINT        NULL,
  store_id            BIGINT        NOT NULL,
  split_room_id       BIGINT        NULL     COMMENT '소분 주문이면 방 id, 일반 주문은 NULL',
  client_order_key    VARCHAR(64)   NULL     COMMENT '앱이 주문서마다 만드는 값. 같은 값으로 다시 온 주문은 새로 만들지 않는다',
  status              VARCHAR(20)   NOT NULL DEFAULT 'PLACED',
  address             VARCHAR(255)  NOT NULL COMMENT '문 앞 배송 주소 (수령 방식은 문 앞 배송 하나)',
  address_lat         DECIMAL(10,7) NOT NULL,
  address_lng         DECIMAL(10,7) NOT NULL,
  request_note        VARCHAR(255)  NULL     COMMENT '고객 요청 사항 (쇼퍼 화면에 표시)',
  delivery_date       DATE          NULL     COMMENT '배송 날짜. 앱이 보내기 전의 일반 주문은 NULL',
  delivery_time       TIME          NULL     COMMENT '고객이 고른 희망 배송 시간. 소분 주문은 NULL',
  fee_rate            DECIMAL(4,3)  NOT NULL COMMENT '예: 0.100',
  discount_rate       DECIMAL(4,3)  NOT NULL DEFAULT 0.000 COMMENT '등급별 수수료 할인율',
  surcharge_applied   BOOLEAN       NOT NULL DEFAULT FALSE,
  item_amount         INT           NOT NULL,
  fee                 INT           NOT NULL,
  delivery_fee        INT           NOT NULL,
  approved_amount     INT           NOT NULL COMMENT '주문 시 승인된 모의 결제 금액',
  refund_amount       INT           NOT NULL DEFAULT 0,
  final_amount        INT           NULL     COMMENT 'PAID 때 확정 (취소면 0)',
  receipt_total       INT           NULL     COMMENT '기기가 읽은 영수증 합계',
  receipt_match_count INT           NULL     COMMENT '기기가 주문과 일치로 본 품목 수',
  delivery_photo_url  VARCHAR(500)  NULL     COMMENT '문 앞 배달 완료 사진',
  cancel_reason       VARCHAR(20)   NULL,
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  paid_at             DATETIME      NULL,
  completed_at        DATETIME      NULL,
  canceled_at         DATETIME      NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_orders_client_key (customer_id, client_order_key),
  KEY idx_orders_status_created (status, created_at),
  KEY idx_orders_customer (customer_id, created_at),
  KEY idx_orders_shopper (shopper_id, status),
  CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users (id),
  CONSTRAINT fk_orders_shopper  FOREIGN KEY (shopper_id)  REFERENCES users (id),
  CONSTRAINT fk_orders_store    FOREIGN KEY (store_id)    REFERENCES store (id),
  CONSTRAINT fk_orders_split_room FOREIGN KEY (split_room_id) REFERENCES split_room (id),
  CONSTRAINT ck_orders_status CHECK (status IN
    ('PLACED', 'ASSIGNED', 'SHOPPING', 'PAID', 'DELIVERING', 'COMPLETED', 'CANCELED')),
  CONSTRAINT ck_orders_cancel_reason CHECK (cancel_reason IS NULL OR cancel_reason IN
    ('CUSTOMER', 'ALL_SOLD_OUT', 'ROOM_LEFT', 'ROOM_DELETED', 'ROOM_NOT_FILLED', 'NO_SHOPPER')),
  CONSTRAINT ck_orders_delivery CHECK (
    (split_room_id IS NOT NULL AND delivery_date IS NOT NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NULL AND delivery_time IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NOT NULL AND delivery_time IS NOT NULL)),
  CONSTRAINT ck_orders_amounts CHECK (
    item_amount >= 0 AND fee >= 0 AND delivery_fee >= 0 AND approved_amount >= 0
    AND refund_amount >= 0 AND refund_amount <= approved_amount
    AND (final_amount IS NULL OR final_amount >= 0))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 8. 주문 품목 (상품명과 단가는 주문 시점 값을 복사)
-- ---------------------------------------------------------------------
CREATE TABLE order_item (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  order_id      BIGINT       NOT NULL,
  product_id    BIGINT       NOT NULL,
  product_name  VARCHAR(100) NOT NULL,
  quantity      INT          NOT NULL,
  unit_price    INT          NOT NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  receipt_price INT          NULL COMMENT '영수증에 찍힌 그 품목 줄 금액(단가×수량, 할인 줄 제외). 품절·못 읽음은 NULL',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_order_item_order (order_id),
  KEY idx_order_item_product (product_id),
  CONSTRAINT fk_order_item_order   FOREIGN KEY (order_id)   REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT fk_order_item_product FOREIGN KEY (product_id) REFERENCES product (id),
  CONSTRAINT ck_order_item_status CHECK (status IN ('PENDING', 'PICKED', 'SOLD_OUT')),
  CONSTRAINT ck_order_item_qty    CHECK (quantity > 0 AND unit_price >= 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 9. 주문 상태 이력 (6단계 진행 바의 시각). changed_by 가 NULL 이면 시스템
-- ---------------------------------------------------------------------
CREATE TABLE order_status_history (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  order_id   BIGINT      NOT NULL,
  status     VARCHAR(20) NOT NULL,
  changed_by BIGINT      NULL,
  changed_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_history_order (order_id, changed_at),
  CONSTRAINT fk_history_order FOREIGN KEY (order_id)   REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT fk_history_user  FOREIGN KEY (changed_by) REFERENCES users (id),
  CONSTRAINT ck_history_status CHECK (status IN
    ('PLACED', 'ASSIGNED', 'SHOPPING', 'PAID', 'DELIVERING', 'COMPLETED', 'CANCELED'))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 10. 후기. 시드 후기는 주문 품목이 없다 (is_seed = TRUE).
--     주문 품목당 후기 1개: UNIQUE 는 NULL 을 여러 개 허용한다.
-- ---------------------------------------------------------------------
CREATE TABLE review (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  user_id       BIGINT        NOT NULL,
  product_id    BIGINT        NOT NULL,
  order_item_id BIGINT        NULL,
  rating        TINYINT       NOT NULL,
  content       VARCHAR(1000) NOT NULL,
  is_seed       BOOLEAN       NOT NULL DEFAULT FALSE,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_order_item (order_item_id),
  KEY idx_review_product (product_id, created_at),
  KEY idx_review_user (user_id),
  CONSTRAINT fk_review_user       FOREIGN KEY (user_id)       REFERENCES users (id),
  CONSTRAINT fk_review_product    FOREIGN KEY (product_id)    REFERENCES product (id),
  CONSTRAINT fk_review_order_item FOREIGN KEY (order_item_id) REFERENCES order_item (id),
  CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5),
  CONSTRAINT ck_review_source CHECK (is_seed = TRUE OR order_item_id IS NOT NULL)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 11. AI 후기 요약 캐시 (A02)
-- ---------------------------------------------------------------------
CREATE TABLE review_summary (
  product_id      BIGINT      NOT NULL,
  features        VARCHAR(200) NOT NULL COMMENT '제품 특징 두 문장, 줄바꿈으로 구분',
  recommended_for VARCHAR(100) NOT NULL,
  based_on_count  INT         NOT NULL COMMENT '요약을 만들 때의 후기 수',
  model           VARCHAR(50) NOT NULL,
  updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (product_id),
  CONSTRAINT fk_summary_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 요약을 다시 만들지와 실패 뒤 언제 다시 해 볼지 (상품당 한 행. 요약이 아직 없는 상품도 실패하면 행이 생긴다)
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

-- 외부 AI 를 부른 횟수 (하루 한 행, 한국 날짜). 하루 상한(bigcart.ai.daily-call-limit)을 넘지 않게 부르기 전에 센다
CREATE TABLE review_summary_daily_call (
  call_date  DATE NOT NULL,
  call_count INT  NOT NULL DEFAULT 0,
  PRIMARY KEY (call_date)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 12. Stamp 이력: 수령 완료된 주문당 1개
-- ---------------------------------------------------------------------
CREATE TABLE stamp_history (
  id         BIGINT   NOT NULL AUTO_INCREMENT,
  user_id    BIGINT   NOT NULL,
  order_id   BIGINT   NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_stamp_order (order_id),
  KEY idx_stamp_user (user_id),
  CONSTRAINT fk_stamp_user  FOREIGN KEY (user_id)  REFERENCES users (id),
  CONSTRAINT fk_stamp_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 13. 알림함 (type 에 따라 앱의 FCM 처리가 갈린다)
-- ---------------------------------------------------------------------
CREATE TABLE notification (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  type       VARCHAR(30)  NOT NULL,
  title      VARCHAR(100) NOT NULL,
  body       VARCHAR(255) NOT NULL,
  order_id   BIGINT       NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  read_at    DATETIME     NULL COMMENT '읽은 시각. NULL 이면 안 읽음',
  PRIMARY KEY (id),
  KEY idx_notification_user (user_id, created_at),
  KEY idx_notification_created (created_at),
  CONSTRAINT fk_notification_user  FOREIGN KEY (user_id)  REFERENCES users (id),
  CONSTRAINT fk_notification_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT ck_notification_type CHECK (type IN
    ('STATUS_CHANGED', 'ITEM_PICKED', 'ITEM_SOLD_OUT', 'AUTO_CANCELED', 'STORE_ARRIVED', 'MEMBERSHIP_RESULT',
     'REVIEW_REMOVED'))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 14. 찜 목록
--     created_at 은 목록을 찜한 순서로 정렬하는 데 쓰므로 다른 테이블과 달리 밀리초까지 둔다.
-- ---------------------------------------------------------------------
CREATE TABLE wishlist (
  user_id    BIGINT      NOT NULL,
  product_id BIGINT      NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id, product_id),
  KEY idx_wishlist_product (product_id),
  CONSTRAINT fk_wishlist_user    FOREIGN KEY (user_id)    REFERENCES users (id)   ON DELETE CASCADE,
  CONSTRAINT fk_wishlist_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 15. 상품 설명 (코스트코 몰 설명에서 배송 안내를 뺀 글자, 줄은 \n 으로 나눔).
--     설명이 있는 상품만 행이 있다
-- ---------------------------------------------------------------------
CREATE TABLE product_description (
  product_id BIGINT NOT NULL,
  content    TEXT   NOT NULL,
  PRIMARY KEY (product_id),
  CONSTRAINT fk_description_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 16. 상품정보제공 고시 항목 (원산지, 보관방법 등). seq 는 코스트코 몰 표시 순서
-- ---------------------------------------------------------------------
CREATE TABLE product_notice (
  product_id BIGINT       NOT NULL,
  seq        SMALLINT     NOT NULL COMMENT '표시 순서, 1부터',
  name       VARCHAR(100) NOT NULL COMMENT '항목 이름. 예: 원산지',
  value      TEXT         NOT NULL,
  PRIMARY KEY (product_id, seq),
  CONSTRAINT fk_notice_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 17. 장바구니. 이름과 가격은 저장하지 않고 product 에서 읽는다. 상품이 두 매장 공통이라 매장도 저장하지 않는다.
--     created_at 은 목록을 담은 순서로 정렬하는 데 쓰므로 찜 목록처럼 밀리초까지 둔다.
-- ---------------------------------------------------------------------
CREATE TABLE cart_item (
  user_id    BIGINT      NOT NULL,
  product_id BIGINT      NOT NULL,
  quantity   INT         NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id, product_id),
  KEY idx_cart_item_product (product_id),
  CONSTRAINT fk_cart_item_user    FOREIGN KEY (user_id)    REFERENCES users (id)   ON DELETE CASCADE,
  CONSTRAINT fk_cart_item_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE,
  CONSTRAINT ck_cart_item_qty     CHECK (quantity BETWEEN 1 AND 999)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 18. 회원별 배송지 목록. 한 회원에 최대 10개이고 개수는 서버가 막는다.
--     uk_user_address_default 는 기본 배송지 행만 user_id 를 넣어서, 기본 배송지가 한 회원에 둘이 되는 것을 막는다.
--     주문에는 이 표를 연결하지 않고 주소를 orders.address 에 복사한다(배송지를 고쳐도 지난 주문은 그대로).
-- ---------------------------------------------------------------------
CREATE TABLE user_address (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  user_id         BIGINT       NOT NULL,
  label           VARCHAR(20)  NOT NULL COMMENT '배송지 이름. 예: 집, 직장',
  zonecode        CHAR(5)      NOT NULL COMMENT '우편번호',
  road_address    VARCHAR(150) NOT NULL,
  detail          VARCHAR(100) NOT NULL DEFAULT '' COMMENT '상세 주소. 없으면 빈 문자열',
  is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user_address_user (user_id),
  UNIQUE KEY uk_user_address_default ((IF(is_default, user_id, NULL))),
  CONSTRAINT fk_user_address_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 19. 후기 신고. 한 회원이 같은 후기를 한 번만 신고한다(uk_review_report_once).
--     신고해도 후기는 그대로 보이고, 관리자가 보고 후기를 지우거나 신고를 기각(DISMISSED)한다.
--     후기가 지워지면(작성자 삭제, 관리자 삭제) 그 후기의 신고도 함께 지워진다.
--     reporter_id 는 관리자 화면에도 내보내지 않는다. 하루 신고 수 상한을 세는 데만 쓴다.
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- 20. 관리자가 지운 후기 기록. review 행은 지워지므로 그때의 글·별점과 삭제 사유를 여기에 남긴다.
--     review_id 는 지워진 후기의 번호라 외래 키를 걸지 않는다.
-- ---------------------------------------------------------------------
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
