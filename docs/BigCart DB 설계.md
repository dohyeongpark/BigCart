# BigCart DB 설계

Dec 11, 2026 · @박도형

MySQL 8.4 스키마(테이블 18개), ERD, 시드 데이터 예시를 정리한 문서다. 전체 컬럼과 제약은 `server/src/main/resources/db/01_schema.sql` 이 기준이고, 이 문서의 예시는 시드 데이터를 넣은 로컬 DB에서 그대로 가져왔다.

## 1. 로컬 DB 띄우기

MySQL은 Docker 컨테이너 하나로 띄우고, 서버(Spring Boot)는 호스트에서 실행한다. Mac은 OrbStack 또는 Docker Desktop을 설치한다.

```bash
cd server
cp .env.example .env          # 비밀번호를 바꾼다 (.env 는 커밋하지 않음)
docker compose up -d          # 처음 뜰 때 db/01~06 SQL 이 순서대로 실행됨
docker compose ps             # STATUS 가 healthy 가 되면 준비 완료
```

| 상황 | 명령 |
| --- | --- |
| SQL을 고친 뒤 처음부터 다시 만들기 | `docker compose down -v && docker compose up -d` |
| 콘솔 접속 | `docker exec -it bigcart-mysql mysql -u bigcart -p bigcart` |
| 중지 (데이터 유지) | `docker compose stop` |

- init 스크립트는 **볼륨이 비어 있을 때 한 번만** 실행된다. SQL을 고쳤다면 `down -v` 로 볼륨까지 지워야 반영된다.
- 서버 접속 정보는 `application-local.properties` 에 있다. `local` 프로필로 실행하고, `.env` 의 값을 환경 변수로 넘긴다.
- IntelliJ Database 탭에서 `localhost:3306` / DB `bigcart` / `.env` 의 계정으로 접속하면 테이블을 볼 수 있다.

### 시연 계정 (비밀번호는 모두 같고, 저장소에 적지 않고 팀 내부에서 따로 공유한다)

| id | 이메일 | 역할 | 용도 |
| --- | --- | --- | --- |
| 1 | admin@bigcart.test | ADMIN | 관리자 웹 (회원권 승인·반려) |
| 2 | minji@bigcart.test | CUSTOMER | 시연 고객 민지 (과거 주문 3건, Stamp 2개) |
| 3 | shopper1@bigcart.test | SHOPPER | 승인된 쇼퍼 |
| 4 | shopper2@bigcart.test | SHOPPER | 승인 대기 쇼퍼 ("인증 대기 중" 화면) |
| 101~108 | reviewer01~08@bigcart.test | CUSTOMER | 가상 후기 작성자 (로그인용 아님) |

## 2. ERD

주요 컬럼만 표시했다. `PK` 기본키, `FK` 외래키, `UK` 유니크.

```mermaid
%%{init: {'layout': 'elk'}}%%
erDiagram
%% ==========================================
%% 1. 관계 정의 (도메인별 그룹핑)
%% ==========================================

%% [회원 · 인증]
    users ||--o{ shopper_membership : "제출 (user_id)"
    users |o--o{ shopper_membership : "심사 (reviewed_by)"

%% [매장 · 상품]
    product ||--o| review_summary : "AI 요약 (product_id)"
    product ||--o| product_description : "상품 설명 (product_id)"
    product ||--o{ product_notice : "고시 항목 (product_id)"

%% [주문 · 결제]
    users ||--o{ orders : "주문 (customer_id)"
    users |o--o{ orders : "배정 (shopper_id)"
    store ||--o{ orders : "대상 매장 (store_id)"
    orders ||--|{ order_item : "포함 (order_id)"
    product ||--o{ order_item : "상품 참조 (product_id)"
    orders ||--|{ order_status_history : "상태 이력 (order_id)"
    users |o--o{ order_status_history : "변경 주체 (changed_by)"

%% [소분 구매]
    store ||--o{ split_room : "장 볼 매장 (store_id)"
    split_room ||--|{ split_room_product : "나눌 상품 1~5개 (split_room_id)"
    product ||--o{ split_room_product : "나눌 상품 (product_id)"
    users ||--o{ split_room : "방장 (host_id)"
    split_room |o--o{ orders : "참여 주문 (split_room_id)"

%% [후기]
    users ||--o{ review : "작성 (user_id)"
    product ||--o{ review : "대상 상품 (product_id)"
    order_item |o--o| review : "구매 인증 (order_item_id)"

%% [혜택 · 알림]
    users ||--o{ stamp_history : "적립 (user_id)"
    orders ||--o| stamp_history : "주문당 1회 (order_id)"
    users ||--o{ notification : "수신 (user_id)"
    orders |o--o{ notification : "관련 주문 (order_id)"

%% [찜]
    users ||--o{ wishlist : "찜 (user_id)"
    product ||--o{ wishlist : "찜 대상 (product_id)"

%% [장바구니]
    users ||--o{ cart_item : "담기 (user_id)"
    product ||--o{ cart_item : "담은 상품 (product_id)"

%% [배송지]
    users ||--o{ user_address : "배송지 (user_id)"

%% ==========================================
%% 2. 엔티티 정의
%% ==========================================

%% --- [도메인 1: 회원 · 인증] ---
    users {
        bigint id PK
        varchar email UK "NOT NULL"
        varchar password_hash "NOT NULL, BCrypt"
        varchar name "NOT NULL"
        varchar nickname UK "NULL, 앞뒤 공백을 뺀 2~20자"
        varchar profile_image_url "NULL, 프로필 사진"
        varchar phone "NOT NULL"
        varchar role "CHECK: CUSTOMER|SHOPPER|ADMIN"
        int stamp_count "DEFAULT 0 (집계 캐시)"
        varchar fcm_token "NULL"
    }

    shopper_membership {
        bigint id PK
        bigint user_id FK "NOT NULL, 제출 쇼퍼"
        varchar card_image_url "NOT NULL"
        varchar status "CHECK: PENDING|APPROVED|REJECTED"
        varchar reject_reason "NULL"
        bigint reviewed_by FK "NULL, 심사 관리자"
    }

%% --- [도메인 2: 매장 · 상품] ---
    store {
        bigint id PK
        varchar name "NOT NULL"
        varchar address "NOT NULL"
        decimal lat "NOT NULL"
        decimal lng "NOT NULL"
        varchar tel "NOT NULL"
        int arrive_radius_m "DEFAULT 200"
        int delivery_radius_km "DEFAULT 20"
    }

    product {
        bigint id PK
        varchar name "NOT NULL"
        varchar category "NOT NULL"
        varchar zone "CHECK: 상온|냉장|냉동"
        int price "NOT NULL"
        varchar unit_desc "예: 1.36kg"
        int unit_price "NULL 허용 (표시 생략)"
        varchar unit_basis "예: 100g, 개, 캔"
        int share_unit_count "NULL 허용 (소분 불가), CHECK: 2 이상"
        varchar image "이미지 URL"
        varchar tags "검색용 키워드"
        int total_order_count "집계 캐시 (COMPLETED+PICKED)"
        decimal rating_avg "집계 캐시"
        int review_count "집계 캐시"
    }

    product_description {
        bigint product_id PK, FK "1:1 식별 관계"
        text content "줄바꿈으로 나눈 글자, HTML 없음"
    }

    product_notice {
        bigint product_id PK, FK "NOT NULL"
        smallint seq PK "코스트코 몰 표시 순서, 1부터"
        varchar name "예: 원산지"
        text value "NOT NULL"
    }

%% --- [도메인 3: 주문 · 결제] ---
    split_room {
        bigint id PK
        bigint store_id FK "NOT NULL"
        bigint host_id FK "NOT NULL, 방장"
        varchar title "30자까지"
        varchar status "CHECK: OPEN|FULL|CANCELED"
        date delivery_date "배송하는 토요일"
        datetime closes_at "모집 마감, 배송일 0시"
    }

    split_room_product {
        bigint id PK
        bigint split_room_id FK "NOT NULL, UK(split_room_id, product_id)"
        bigint product_id FK "NOT NULL"
        int bundle_price "스냅샷: 방을 만든 때의 묶음 가격"
        int bundle_count "스냅샷: 낱개 수, CHECK: 2 이상"
        int unit_price "묶음 가격 ÷ 낱개 수, 100원 단위로 올림"
    }

    orders {
        bigint id PK
        bigint customer_id FK "NOT NULL"
        bigint shopper_id FK "NULL (배정 전)"
        bigint store_id FK "NOT NULL"
        bigint split_room_id FK "NULL (일반 주문)"
        varchar status "CHECK: PLACED~COMPLETED|CANCELED"
        varchar address "NOT NULL, 문 앞 배송지"
        varchar request_note "NULL, 고객 요청 사항"
        date delivery_date "NULL (앱이 보내기 전의 일반 주문)"
        time delivery_time "NULL (소분 주문), 고객이 고른 희망 배송 시간"
        decimal fee_rate "스냅샷: 주문 시점 수수료율"
        decimal discount_rate "스냅샷: 주문 시점 할인율"
        boolean surcharge_applied "스냅샷: 할증 적용 여부"
        int item_amount "상품 총액"
        int fee "수수료"
        int delivery_fee "배송비"
        int approved_amount "모의 승인액"
        int refund_amount "환불액 (<= approved_amount)"
        int final_amount "최종 확정액 (PAID 시점)"
        int receipt_total "NULL, 기기가 읽은 영수증 합계 (참고용)"
        int receipt_match_count "NULL, 기기가 주문과 일치로 본 품목 수 (참고용)"
        varchar delivery_photo_url "NULL, 문 앞 배달 완료 사진"
        varchar cancel_reason "NULL, CHECK: 4장 코드 값"
    }

    order_item {
        bigint id PK
        bigint order_id FK "NOT NULL"
        bigint product_id FK "NOT NULL"
        varchar product_name "스냅샷: 주문 시점 상품명"
        int quantity "NOT NULL"
        int unit_price "스냅샷: 주문 시점 단가"
        varchar status "CHECK: PENDING|PICKED|SOLD_OUT"
        int receipt_price "NULL, 영수증 줄 금액 (단가x수량, 할인 줄 제외). 품절·못 읽음은 NULL (참고용)"
    }

    order_status_history {
        bigint id PK
        bigint order_id FK "NOT NULL"
        varchar status "NOT NULL"
        bigint changed_by FK "NULL (시스템 자동 변경)"
        datetime changed_at "NOT NULL"
    }

%% --- [도메인 4: 후기 · AI] ---
    review {
        bigint id PK
        bigint user_id FK "NOT NULL"
        bigint product_id FK "NOT NULL"
        bigint order_item_id FK, UK "NULL (is_seed=TRUE만 허용)"
        tinyint rating "CHECK: 1~5"
        varchar content "NOT NULL"
        boolean is_seed "DEFAULT FALSE"
        datetime created_at "NOT NULL"
    }

    review_summary {
        bigint product_id PK, FK "1:1 식별 관계"
        varchar features "제품 특징 두 문장, 줄바꿈으로 구분"
        varchar recommended_for "추천 대상"
        int based_on_count "요약 기준 후기 수"
        varchar model "예: gpt-5.4-nano"
    }

%% --- [도메인 5: 혜택 · 알림 · 찜 · 장바구니 · 설정] ---
    stamp_history {
        bigint id PK
        bigint user_id FK "NOT NULL"
        bigint order_id FK, UK "NOT NULL (주문당 1회)"
        datetime created_at "NOT NULL"
    }

    notification {
        bigint id PK
        bigint user_id FK "NOT NULL"
        varchar type "CHECK: STATUS_CHANGED 등 6종"
        varchar title "NOT NULL"
        varchar body "NOT NULL"
        bigint order_id FK "NULL (회원권 심사 알림 등)"
        datetime read_at "NULL = 안 읽음"
    }

    wishlist {
        bigint user_id PK, FK "NOT NULL"
        bigint product_id PK, FK "NOT NULL"
        datetime created_at "NOT NULL, 밀리초까지"
    }

    cart_item {
        bigint user_id PK, FK "NOT NULL"
        bigint product_id PK, FK "NOT NULL"
        int quantity "CHECK: 1~999"
        datetime created_at "NOT NULL, 밀리초까지"
    }

    user_address {
        bigint id PK
        bigint user_id FK "NOT NULL"
        varchar label "예: 집, 직장"
        char zonecode "우편번호 5자리"
        varchar road_address "NOT NULL"
        varchar detail "상세 주소, 없으면 빈 문자열"
        varchar recipient_name "NULL 허용"
        varchar recipient_phone "NULL 허용"
        boolean is_default "회원당 하나만 TRUE"
        datetime created_at "NOT NULL"
    }

    app_setting {
        varchar setting_key PK "fee_rate, catalog_version 등"
        varchar setting_value "NOT NULL"
    }
```

## 3. 테이블 한눈에 보기

| 테이블 | 역할 | 요구사항 | 시드 행 수 |
| --- | --- | --- | --- |
| `app_setting` | 수수료율·배송비·할증·카탈로그 버전 (코드에 고정하지 않는 값) | F06, A01 | 5 |
| `users` | 고객·쇼퍼·관리자 | F02~F05, F07 | 12 |
| `shopper_membership` | 쇼퍼 회원권 사진 심사. 재제출하면 행을 새로 쌓고 **최신 행**으로 판정. 승인은 `reviewed_at` 날짜 + 1년까지 유효. 심사가 끝나면 사진 파일은 지우고 `card_image_url` 값만 남긴다 | M01 | 2 |
| `store` | 매장 2곳. 상품은 두 매장 공통 | F01, F16, S02 | 2 |
| `product` | 상품 (두 매장 공통) | F01, F09, A01 | 415 |
| `product_description` | 상품 설명. 코스트코 몰 설명에서 배송 안내를 뺀 글자. 설명이 있는 상품만 행이 있다 | F09 | 349 |
| `product_notice` | 상품정보제공 고시 항목(원산지, 보관방법 등). 상품마다 코스트코 몰 표시 순서(`seq`)로 여러 행 | F09 | 4,111 (상품 349개) |
| `orders` | 주문 1건. 상태와 금액을 모두 서버가 관리 | F06, F08, O01~O04 | 3 |
| `split_room` | 소분 방. 묶음 상품을 여러 고객이 낱개로 나눠 산다. 모인 수량과 참여 인원은 저장하지 않고 취소되지 않은 `orders` 에서 센다 | — | 0 (시연용은 `server/db-demo/split_rooms.sql`) |
| `split_room_product` | 소분 방에서 나누는 상품(방마다 1~5개, 상품마다 1묶음)과 방을 만든 때의 가격 | — | 0 |
| `order_item` | 주문 품목과 품목별 장보기 상태 | S03, O02 | 7 |
| `order_status_history` | 상태가 바뀐 시각 (6단계 진행 바) | O01 | 14 |
| `review` | 상품 후기 | F10~F13, A02 | 65 |
| `review_summary` | AI 후기 요약 캐시 | A02 | 0 (서버가 생성) |
| `stamp_history` | Stamp 적립 이력 | F14 | 2 |
| `notification` | 알림함 | F17 | 4 |
| `wishlist` | 고객이 찜한 상품. 고객 한 명이 상품 하나를 한 번만 찜한다(기본키). 찜한 순서는 `created_at` | — | 0 |
| `cart_item` | 고객별 장바구니. 고객 한 명에 상품 하나당 한 줄(기본키)이고 수량은 1~999. 담은 순서는 `created_at`. 이름과 가격은 저장하지 않고 `product` 에서 읽는다 | F06 | 0 |
| `user_address` | 고객별 배송지 목록. 고객 한 명에 최대 10개이고 그중 하나가 기본 배송지. 주문은 이 표를 참조하지 않고 주소를 `orders.address` 에 복사한다 | F06 | 0 |

앱 로컬(Room)의 `catalog_cache`, `my_order_history` 는 이 DB에 없다. 앱 로컬에도 이름이 같은 `cart_item` 이 있다. 위 테이블의 회원별 사본이고, 아직 서버로 못 보낸 변경을 표시하는 `dirty` 칸이 더 있다.

## 4. 코드 값

| 컬럼 | 값 |
| --- | --- |
| `users.role` | `CUSTOMER`, `SHOPPER`, `ADMIN` |
| `shopper_membership.status` | `PENDING`, `APPROVED`, `REJECTED`. API 가 주는 `EXPIRED`(승인 뒤 1년이 지남)는 저장하지 않고 조회할 때 계산한다 |
| `orders.status` | `PLACED` 접수 → `ASSIGNED` 배정 → `SHOPPING` 장보기 → `PAID` 결제 → `DELIVERING` 배송 → `COMPLETED` 수령, 또는 `CANCELED` |
| `orders.cancel_reason` | `CUSTOMER` 고객 취소, `ALL_SOLD_OUT` 전 품목 품절 자동 취소. 소분 주문: `ROOM_LEFT` 방에서 나감, `ROOM_DELETED` 방장이 방을 지움, `ROOM_NOT_FILLED` 마감까지 안 참, `NO_SHOPPER` 배송일 낮 12시까지 수락 없음 |
| `orders.delivery_time` | 고객이 고른 희망 배송 시간. 11:00~20:00 정각인지는 서버(`DeliverySchedule`)가 검사한다. 소분 주문은 시간을 정하지 않아 NULL |
| `split_room.status` | `OPEN` 모집 중, `FULL` 다 참(배송이 끝나도 그대로), `CANCELED` 닫힘(삭제, 안 참, 쇼퍼 없음, 품절) |
| `order_item.status` | `PENDING` 대기, `PICKED` 담음, `SOLD_OUT` 품절 |
| `notification.type` | `STATUS_CHANGED`, `ITEM_PICKED`, `ITEM_SOLD_OUT`, `AUTO_CANCELED`, `STORE_ARRIVED`, `MEMBERSHIP_RESULT` |
| `product.zone` | `상온`, `냉장`, `냉동` (쇼퍼 화면의 구역 묶음) |

값을 추가하려면 `01_schema.sql` 의 `CHECK` 제약과 서버 enum을 같이 고친다.

## 5. DB가 막아 주는 것과 서버가 해야 하는 것

### DB 제약으로 막힘 (잘못 넣으면 SQL 오류)

| 규칙 | 제약 |
| --- | --- |
| 이메일 중복 가입 | `users.email` UNIQUE |
| 닉네임 중복 | `users.nickname` UNIQUE (닉네임을 정하지 않은 NULL은 여러 개 허용) |
| 정해진 값이 아닌 상태·역할·type | `CHECK` |
| 주소 없는 주문 | `orders.address`·`address_lat`·`address_lng` NOT NULL |
| 승인 금액보다 큰 환불, 음수 금액 | `ck_orders_amounts` |
| 같은 주문에 Stamp 두 번 | `stamp_history.order_id` UNIQUE |
| 같은 주문 품목에 후기 두 번 | `review.order_item_id` UNIQUE (시드 후기의 NULL은 여러 개 허용) |
| 주문 품목 없는 일반 후기 | `ck_review_source` (`is_seed = TRUE` 일 때만 NULL 허용) |
| 별점 1~5 밖 | `ck_review_rating` |
| 같은 상품을 두 번 찜 | `wishlist` 기본키 `(user_id, product_id)` |
| 한 고객의 장바구니에 같은 상품이 두 줄 | `cart_item` 기본키 `(user_id, product_id)` |
| 장바구니 수량 1~999 밖 | `ck_cart_item_qty` |
| 한 고객의 기본 배송지가 두 곳 | `uk_user_address_default` (기본 배송지 행만 `user_id` 를 넣는 함수 인덱스) |
| 묶음을 1개 이하로 나누기 | `ck_product_share_unit`, `ck_split_room_product_amounts` |
| 날짜와 시간 중 하나만 있는 일반 주문, 날짜가 없거나 시간이 있는 소분 주문 | `ck_orders_delivery` |

### 서버 코드가 맡아야 함

- **동시 수락**: `UPDATE orders SET shopper_id=?, status='ASSIGNED' WHERE id=? AND status='PLACED'` 의 영향 행 수가 0이면 `ORDER_ALREADY_ASSIGNED`.
- **소분 방의 수량**: 방이나 그 방의 주문을 바꾸는 요청은 모두 `split_room` 행을 먼저 `FOR UPDATE` 로 잠그고 상품마다 모인 수량을 센다. 그래서 낱개 수를 넘겨 받지 않는다. 트랜잭션은 `READ_COMMITTED` 로 연다.
- **상태 전이 순서**: DB는 값만 검사하고 순서는 검사하지 않는다. 전이할 때마다 `order_status_history` 에 한 행을 쌓는다.
- **금액 계산**: 아래 규칙대로 서버가 계산해 저장한다. 주문 시점의 `fee_rate`, `discount_rate`, `surcharge_applied` 를 주문에 복사해 두어 설정값이 바뀌어도 과거 주문을 다시 계산할 수 있다.
- **집계 컬럼 갱신**: `product.rating_avg`, `review_count` (후기 CRUD 때), `product.total_order_count` (일반 주문 `COMPLETED` 때 `PICKED` 수량만. 소분 주문은 낱개라서 넣지 않는다), `users.stamp_count` (Stamp 적립 때).
- **알림 읽음**: `notification.read_at` 이 NULL 이면 안 읽음이다. `POST /api/notifications/read-all` 이 `WHERE user_id = ? AND read_at IS NULL` 로 본인의 안 읽은 알림에만 시각을 채운다.
- **찜**: `PUT /api/wishlist/{productId}` 는 `INSERT … ON DUPLICATE KEY UPDATE user_id = user_id` 라서 이미 찜한 상품이면 아무것도 바꾸지 않는다(`created_at` 도 그대로). DB 는 푸드코트를 모르므로 없는 상품과 푸드코트 메뉴는 서버가 404 로 막는다.
- **장바구니**: `PUT /api/cart/{productId}` 는 `INSERT … ON DUPLICATE KEY UPDATE quantity = ?` 라서 이미 담은 상품이면 수량만 바꾼다(`created_at` 은 그대로). 푸드코트 메뉴는 찜과 같은 기준으로 404 다. 주문을 만들어도 서버는 장바구니를 비우지 않는다.
- **배송지**: 회원당 10개 제한은 서버가 회원 행을 잠그고(`FOR UPDATE`) 센다. 첫 배송지는 기본이 되고, 기본 배송지를 지우면 남은 것 중 가장 먼저 추가한 것이 기본이 된다.
- **카탈로그 버전**: 상품 데이터를 바꾸면 `app_setting.catalog_version` 을 올린다. 앱은 이 값으로 `GET /api/catalog?version=` 을 호출한다.

### 금액 규칙 (원 단위 정수)

```
item_amount     = Σ(unit_price × quantity)
fee             = item_amount × fee_rate × (1 − discount_rate)   ← 100원 단위로 올림
delivery_fee    = 3,500 (surcharge_on 이면 4,500)
approved_amount = item_amount + fee + delivery_fee        ← 주문 시 모의 승인
refund_amount   = 품절 품목 금액 합 (전 품목 품절·고객 취소면 approved_amount 전액)
final_amount    = approved_amount − refund_amount         ← PAID 때 확정

소분 주문의 unit_price = split_room_product.unit_price = 묶음 가격 ÷ 낱개 수   ← 100원 단위로 올림
```

## 6. 데이터 예시

### app_setting

| setting_key | setting_value |
| --- | --- |
| fee_rate | 0.10 |
| delivery_fee | 3500 |
| surcharge_fee | 4500 |
| surcharge_on | false |
| catalog_version | 9 |

### store

| id | name | address | lat | lng | tel | arrive_radius_m | delivery_radius_km |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 코스트코 대구점 | 대구광역시 북구 검단로 97 (산격동 1817) | 35.9063700 | 128.6180920 | 1899-9900 | 200 | 20 |
| 2 | 코스트코 대구혁신도시점 | 대구광역시 동구 첨단로 10 (신서동 1187) | 35.8770050 | 128.7307470 | 1899-9900 | 200 | 20 |

매장 주소는 코스트코코리아 매장 정보, 좌표는 네이버지도에서 도로명주소를 검색한 값이다(2026-12-20). 1899-9900은 매장 직통이 아니라 대표번호다.

### users · shopper_membership

| id | email | name | role | stamp_count |
| --- | --- | --- | --- | --- |
| 2 | minji@bigcart.test | 김민지 | CUSTOMER | 2 |
| 3 | shopper1@bigcart.test | 이쇼퍼 | SHOPPER | 0 |
| 4 | shopper2@bigcart.test | 박대기 | SHOPPER | 0 |

| id | user_id | status | card_image_url | reviewed_by |
| --- | --- | --- | --- | --- |
| 1 | 3 | APPROVED | /uploads/membership/demo-shopper1.jpg | 1 |
| 2 | 4 | PENDING | /uploads/membership/demo-shopper2.jpg | NULL |

### product

| id | name | category | zone | price | unit_desc | unit_price | unit_basis | tags | total_order_count | rating_avg | review_count |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2 | 커클랜드 시그니춰 아몬드 1.36kg | 견과류 | 상온 | 21990 | 1.36kg | 1617 | 100g | 간식,안주,비건 | 1 | 4.4 | 8 |
| 37 | 매일 바이오 그릭요거트 무가당 플레인 400G X 6 | 유제품 | 냉장 | 21990 | 400g x 6 | 92 | 10g | 아침,간식,요구르트,저당,다이어트,브런치 | 1 | 4.4 | 8 |
| 124 | 농심 신라면 120g x 30개 | 간편식 | 상온 | 24990 | 120g x 30개 | 694 | 100g | 야식,혼밥,캠핑,대용량 | 1 | 4.0 | 4 |

- 화면 표시 예: `1.36kg · 21,990원 · 100g당 1,617원`
- `image` 컬럼(코스트코 이미지 URL)은 표에서 생략했다.
- `unit_price` 가 NULL인 상품이 17개 있다 (푸드코트 14개, 1개입이라 단위 가격이 상품 가격과 같은 id 364, 마리 단위로 파는 치킨 id 409·411). 이때는 단위당 가격을 숨긴다.
- `share_unit_count` 는 소분 구매 때 묶음을 나누는 낱개 수다(신라면 `120g x 30개` 는 30). 앱과 같이 규격의 마지막 x 뒤 숫자로 정한다(생수 `2L x 6 x 6팩` 은 36병이 아니라 6팩). 값이 있는 상품만 소분할 수 있다. 방장이 개수를 입력하면 "연어 1.2kg을 12로 나누기" 같은 값을 막을 수 없어서, 라면 10개·즉석밥 12개·생수와 탄산수 5개·참치와 스팸 9개, 모두 36개에만 `products.csv` 에서 채웠다. 6~40개로 나뉘는 상온 상품 중에서 골랐고, 개당 가격을 100원 단위로 올린 합계가 묶음 가격보다 10% 넘게 비싸지는 생수·탄산수 4개(id 30, 84, 85, 86)는 뺐다. 위 표에서는 이 컬럼을 생략했다.
- `unit_basis` 는 대개 `100g`, `10g`, `100㎖`, `10㎖` 처럼 숫자로 시작한다. 숫자 없이 `개`, `캔`, `장`, `미터` 인 상품이 31개 있다 (id 15, 88, 생활용품, 개입 단위 베이커리 등). 이때는 "1개당 783원"처럼 1을 붙여 표시한다.
- 같은 카테고리 안에서는 단위 가격 기준을 맞춘다 (예: 가공육·과자·스낵은 `10g`, 정육·수산은 `100g`). 매장에서 수집해 단위 가격이 없던 상품은 `unit_desc` 의 총용량으로 계산해 넣었다.
- 카테고리는 24개다 (간편식 43, 소스·조미료 42, 생활용품 39, 유제품 37, 생수·음료 27, 가공육 21, 과일 20, 정육 18, 채소 17, 오일 14 …). 델리 코너의 즉석조리 상품은 따로 나누지 않고 간편식에 넣고 `델리` 태그를 단다.
- DB 에는 하위 카테고리만 둔다. 앱 카테고리 탭은 아래 9개 상위 탭으로 묶는다 (최종 확정, 앱 반영 전). 푸드코트(14)는 카탈로그와 카테고리 탭에서 뺀다.

| 상위 탭 | 하위 카테고리 (product.category) | 상품 수 |
| --- | --- | --- |
| 채소·과일 | 채소, 과일 | 37 |
| 정육·수산 | 정육, 가공육, 수산, 계란 | 62 |
| 유제품 | 유제품 | 37 |
| 베이커리 | 베이커리, 시리얼 | 17 |
| 간편식 | 간편식, 통조림, 두부·반찬, 면·곡물 | 66 |
| 간식 | 과자·스낵, 견과류, 건과일, 디저트, 건강식품 | 43 |
| 음료 | 생수·음료, 커피·차 | 44 |
| 양념·오일 | 소스·조미료, 오일 | 56 |
| 생활용품 | 생활용품 | 39 |

### product_description · product_notice

`GET /api/products/{productId}` 의 `description`, `notices` 로 나간다. 코스트코 몰 상품 설명·고시를 2026-12-11~21 에 받아 `scripts/seed/export_details.py` 가 글자만 남겼다. 설명에서는 "배송 불가 지역", "보관 및 배송 방법", "구매 전 확인 사항" 같은 절을 통째로 빼고, 남은 글에서 "배송"·"택배"·"출고"·"아이스팩" 이 든 문장을 뺐다(빅카트는 쇼퍼가 매장에서 사 문 앞까지 가져다준다). 고시는 받은 그대로 둔다.

상품 2 의 `content` 앞부분:

```
캘리포니아는 전세계 아몬드 생산의 82%를 차지한는 최대 생산지입니다. …
커클랜드 시그니춰는
• 코스트코 자사 브랜드(PB)로서 1995년, …
제품 구성
• 아몬드 1.36kg
```

| product_id | seq | name | value |
| --- | --- | --- | --- |
| 2 | 1 | 제품명 | 커클랜드 시그니춰 아몬드 1.36kg |
| 2 | 2 | 식품의 유형(농수축산물의 경우, 품목 또는 명칭) | 농산물 |
| 2 | 3 | 생산자 및 소재지 | PARAMOUNT FARMS, INC. … |

- source_code 가 있는 상품 401개 중 351개에 상세가 있다(설명과 고시 둘 다 347개, 설명만 2개, 고시만 2개). 없는 50개 중 40개는 온라인몰에 없는 매장 전용 상품이고, 10개는 2026-12-22 에 추가해 온라인몰을 아직 조회하지 않았다(id 406~415). 푸드코트 14개는 source_code 가 없다.
- 상세는 A01 카탈로그에 넣지 않아 `catalog_version` 과 상관없다.

### orders · order_item · order_status_history

민지(2)의 과거 주문 3건이다. 담당 쇼퍼는 이쇼퍼(3), 매장은 대구점(1)이다.

| id | status | item_amount | fee | delivery_fee | approved_amount | refund_amount | final_amount | cancel_reason |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | COMPLETED | 86970 | 8700 | 3500 | 99170 | 0 | 99170 | |
| 2 | COMPLETED | 58970 | 5900 | 3500 | 68370 | 16990 | 51380 | |
| 3 | CANCELED | 20990 | 2100 | 3500 | 26590 | 26590 | 0 | CUSTOMER |

- #1: 신라면·햇반·아몬드를 모두 담음. 민지가 신라면 후기를 쓸 수 있다 (후기 4개 → 5개가 되어 AI 요약이 나타남).
- #2: 계란이 품절돼 16,990원을 환불했다 (아래 품목 표).
- #3: 쇼퍼 배정 전에 고객이 취소해 전액 환불했다. `shopper_id` 는 NULL이다.

주문 #2의 품목:

| id | order_id | product_id | product_name | quantity | unit_price | status | receipt_price |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 4 | 2 | 37 | 매일 바이오 그릭요거트 무가당 플레인 400G X 6 | 1 | 21990 | PICKED | 21990 |
| 5 | 2 | 63 | 칠레 블루베리 1kg x 2 | 1 | 19990 | PICKED | 19990 |
| 6 | 2 | 61 | 한스팜 자연을품은동물복지란20ea x 2 | 1 | 16990 | SOLD_OUT | NULL |

`receipt_price` 는 쇼퍼 앱이 결제 때 보내는 영수증 줄 금액이다. 시드는 수량이 모두 1이라 단가와 같다.

주문 #2의 상태 이력 (6단계 진행 바):

| status | changed_by | changed_at |
| --- | --- | --- |
| PLACED | 2 (고객) | 2026-12-05 09:30 |
| ASSIGNED | 3 (쇼퍼) | 2026-12-05 09:41 |
| SHOPPING | 3 | 2026-12-05 10:25 |
| PAID | 3 | 2026-12-05 11:05 |
| DELIVERING | 3 | 2026-12-05 11:15 |
| COMPLETED | 3 | 2026-12-05 11:50 |

### review

시연용 가상 후기 65개(상품 10개)가 있다. 모두 `is_seed = 1`, `order_item_id = NULL` 이다.

| id | user_id | product_id | rating | content | is_seed | created_at |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 101 | 2 | 5 | 알이 크고 고소해요. 아침마다 한 줌씩 먹는데 한 달 넘게 먹어도 남아요. | 1 | 2026-11-02 12:00 |
| 2 | 102 | 2 | 4 | 맛은 좋은데 양이 정말 많아요. 지퍼백이 아니라서 밀폐용기에 나눠 담았어요. | 1 | 2026-11-05 12:00 |
| 4 | 104 | 2 | 3 | 혼자 먹기엔 너무 많아서 반은 눅눅해졌어요. 냉동 보관을 추천해요. | 1 | 2026-11-14 12:00 |

후기가 있는 상품: 아몬드(2) 8개, 그릭요거트(37) 8개, 계란(61) 7개, 블루베리(63) 7개, 햇반(115) 7개, 그래놀라(107) 6개, 새우만두(72) 6개, 생수(25) 6개, 원두(18) 6개, 신라면(124) **4개** (요약 카드 숨김 시연용).

### review_summary (서버가 생성)

시드에는 없다. 서버가 SSAFY GMS 로 만들어 넣는 행의 형태는 다음과 같다.

| product_id | features | recommended_for | based_on_count | model |
| --- | --- | --- | --- | --- |
| 2 | 알이 크고 고소해서 아침마다 한 줌 먹기 좋다고 해요⏎양이 많아서 밀폐용기에 나눠 담지 않으면 금방 눅눅해질 수 있대요 | 간식으로 요거트에 올려 먹으려는 분 | 8 | gpt-5.4-nano |

`features` 의 ⏎ 는 줄바꿈 문자다. 앞 문장은 상품이 어떤지, 뒤 문장은 사기 전에 알아 둘 점이다(2026-12-22 에 `pros`·`cons` 를 이 컬럼 하나로 바꿨다).

`product.review_count - based_on_count >= 5` 가 되면 다시 생성한다.

### stamp_history · notification

| id | user_id | order_id | created_at |
| --- | --- | --- | --- |
| 1 | 2 | 1 | 2026-11-28 12:20 |
| 2 | 2 | 2 | 2026-12-05 11:50 |

| id | user_id | type | title | body | order_id |
| --- | --- | --- | --- | --- | --- |
| 2 | 2 | ITEM_SOLD_OUT | 품절된 상품이 있어요 | 한스팜 자연을품은동물복지란20ea x 2 상품이 품절돼 16,990원을 환불해 드려요. | 2 |
| 4 | 2 | STATUS_CHANGED | 주문이 취소됐어요 | 요청하신 주문이 취소돼 26,590원 전액 환불돼요. | 3 |

## 7. SQL 파일과 시드 데이터 고치는 법

| 파일 (`server/src/main/resources/db/`) | 내용 | 고치는 방법 |
| --- | --- | --- |
| `01_schema.sql` | 테이블 18개 (제출용 DDL) | 직접 수정 |
| `02_seed_base.sql` | 설정값, 매장, 시연 계정 | 직접 수정 |
| `03_seed_product.sql` | 상품 415개 | **직접 고치지 않는다.** `scripts/seed/products.csv` 를 고치고 생성 |
| `04_seed_review.sql` | 후기 작성자 8명, 후기 65개 | **직접 고치지 않는다.** `scripts/seed/reviews.json` 을 고치고 생성 |
| `05_seed_order.sql` | 민지의 과거 주문 3건, Stamp, 알림 | 직접 수정. 상품 가격·이름을 바꾸면 같이 고친다 |
| `06_seed_product_detail.sql` | 상품 설명 349개, 고시 4,111항목 | **직접 고치지 않는다.** `scripts/seed/export_details.py` 로 `product_details.json` 을 만들고 생성. 두 테이블을 비우고 다시 넣으므로 운영 DB 에도 그대로 실행한다 |

```bash
python3 scripts/seed/build_seed.py --check   # 검증만
python3 scripts/seed/export_details.py       # raw/ 의 코스트코 응답 → product_details.json (상세를 새로 받았을 때만)
python3 scripts/seed/build_seed.py           # 03, 04, 06 생성
cd server && docker compose down -v && docker compose up -d
```

- 시연용 소분 방은 `server/db-demo/split_rooms.sql` 로 넣는다. 시드가 아니라서 자동으로 실행되지 않고, 실행할 때마다 그날 기준 배송일로 방 3개가 새로 생긴다.
- 시연용 대량 후기는 `server/db-demo/reviews.sql` 로 넣는다. 로그인할 수 없는 가상 작성자 989명(`bulk-reviewer-NNNN@bigcart.test`)이 상품 400개에 후기 19,651개를 단다. 시드가 아니라서 자동으로 실행되지 않고, 여러 번 실행해도 결과가 같다. 위 시드 후기 65개와 고객이 쓴 후기는 건드리지 않는다. 문장은 `scripts/seed/review_bank` 에 있고 `python3 scripts/seed/build_demo_reviews.py` 로 다시 만든다. 신라면(124)은 후기 4개 시연(주문 #1)을 위해 넣지 않는다(`--all` 을 주면 넣는다). AI 요약은 넣지 않는다.
- `products.csv` 의 `id` 는 후기와 주문이 참조하므로 한 번 정한 번호는 바꾸지 않는다.
- 상품 데이터를 바꾸면 `02_seed_base.sql` 의 `catalog_version` 을 올린다.

## 8. 미정 사항

- [x] 일부 품절 시 수수료를 다시 계산할지 (다시 계산하지 않음, 2026-12-14 확정)
- [x] 픽업존 수령 (2026-12-14 픽업 수령 자체를 제거. 운영 DB 는 `server/db-migration/2026-12-14_remove_pickup.sql` 로 변경)
- [ ] JWT Refresh Token을 DB에 저장할지 (저장하면 `refresh_token` 테이블 추가)
- [x] 카테고리 24개를 앱 탭으로 어떻게 묶을지 (6절 product 의 상위 탭 9개로 확정)
- [ ] 상품 `tags` 를 상품별로 다듬을지 (지금은 수집 검색어 묶음 단위라 같은 묶음 상품의 태그가 거의 같음. 예: 견과류 12개 중 10개가 `간식,안주,비건`)
- [ ] "지금 많이 담는 상품" 시연용 주문 데이터 보강 (지금은 주문 2건이라 1회 주문된 상품 5개뿐)
- [ ] 회원권 사진 시연 이미지를 `server/uploads/` 에 준비
