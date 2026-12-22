# BigCart 소분 구매 서버 작업

2026-12-22 정리. 소분 구매 화면은 앱에 있고, 매장·상품만 서버에서 읽고 방과 주문은 가짜 데이터로 돌아간다. 이 문서는 소분 구매의 규칙, 서버 API, 앱에 부탁할 것을 적는다. **서버 작업(5장 1~7단계)은 끝났고, 앱 연결이 남았다.** 새 서버를 배포하기 전에 운영 DB 에 2장의 SQL 두 개를 먼저 실행한다.

- 앱 쪽 기준: `master` `a09024b`(2026-12-22) 의 `android/customer/.../data/groupbuy/GroupBuy.kt`, `android/customer/GROUP_BUY_PROGRESS.md`
- 진행표가 기준으로 적은 `docs/figma/화면별_상호작용.md` 는 어느 브랜치에도 없어서 보지 못했다.

## 1. 규칙

**방**

- 고객만 만들고 참여한다. 매장은 코스트코 대구점과 대구혁신도시점이고, 방 하나에 상품은 하나다.
- `product.share_unit_count` 에 값이 있는 상품만 나눌 수 있다(36개). 방장은 개수를 입력하지 않는다.
- 제목은 30자까지다. 비우면 "함께 나눠요"로 넣는다.
- 인원 제한은 없다. 주문이나 수량 수정으로 모인 수량이 낱개 수와 같아지면 다 찬 방이다.
- 참여 인원은 주문한 사람만 센다. 방장도 주문해야 1명이라서 새 방은 0명이다.
- 방 삭제는 방장만, 모집 중이고 다른 참여자가 없을 때만 할 수 있다. 방장이 주문했으면 전액 환불한다.

**금액**

- 개당 가격 = 묶음 가격 ÷ 낱개 수, 100원 단위로 올림. 방을 만든 때의 값으로 고정하고, 올려서 남는 차액은 돌려주지 않는다.
- 대행 수수료와 배달비는 참여자마다 일반 주문과 같은 규칙으로 낸다. 수수료는 상품 금액의 10%에 등급 할인을 적용하고 100원 단위로 올린다. 배달비는 3,500원이고 할증이 켜지면 4,500원이다. 수수료율과 배달비는 `app_setting` 에서 읽는다.
- 예: 신라면(24,990원, 30개)은 개당 900원이다. 등급 할인이 없는 고객이 3개를 사면 상품 2,700원 + 수수료 300원 + 배달비 3,500원 = 6,500원이다.

**참여**

- 주문(모의 결제)하면 참여한다. 한 사람은 한 방에 주문을 하나만 가질 수 있다. 나갔으면 다시 참여할 수 있다.
- 장바구니에 담아 둔 수량은 맡아 두지 않는다. 주문하는 순간 남은 수량을 확인한다.
- 모집 중에는 수량을 고치거나 나갈 수 있다. 나가면 전액 환불한다.
- 방이 다 차면 수량 수정도 나가기도 할 수 없다. 주문 취소 API 는 소분 주문이면 언제나 거절한다.

**배송일과 마감**

- 배송일은 방을 만든 날의 2일 뒤부터 처음 오는 토요일이다. 모집은 그 전날인 금요일 밤 12시에 끝난다. 12/24(목)에 만들면 12/26(토), 12/25(금)에 만들면 1/2(토)에 배송한다.
- 마감까지 안 차면 주문을 모두 자동 취소하고 전액 환불한다.
- 다 찼는데 배송일 낮 12시까지 수락한 쇼퍼가 없어도 모두 자동 취소하고 전액 환불한다. 다 찬 방은 고객이 취소할 수 없어서, 그대로 두면 돈을 돌려받을 길이 없다.
- 소분 주문은 배송 시간대를 정하지 않는다(2026-12-22 결정). 고객과 쇼퍼에게는 배송일만 보여 준다.

**쇼퍼**

- 다 찬 방만 보인다. 새 주문 목록에는 방마다 1건만 보여 준다(주문 id 가 가장 작은 것).
- 한 건을 수락하면 그 방의 주문을 모두 맡는다. 매장 도착·담기·품절·결제 완료·배송 출발은 한 번 누르면 방 전체에 적용하고, 문 앞 사진은 주문마다 찍는다.
- 배송지는 매장에서 가까운 순으로 보여 준다. 수락 전에는 동네만 보이고, 전체 주소와 거리는 수락한 뒤에 보인다.
- 품절이면 방의 주문을 모두 취소하고 전액 환불한다.
- 배송일 전에도 장보기를 시작할 수 있다(12/24 시연 때문).

**그 밖**

- 주문 상태는 새로 만들지 않는다. 앱은 모르는 상태값이 하나라도 오면 주문 목록 전체를 읽지 못한다. 방이 차기를 기다리는 주문은 `PLACED` 다.
- 스탬프는 일반 주문처럼 받은 주문마다 1개다.
- "많이 주문한 순" 집계(`product.total_order_count`)에는 넣지 않는다. 낱개 수량이 묶음 수량과 섞이면 순위가 틀어진다.

## 2. DB

바뀐 것은 `product.share_unit_count` 컬럼, `split_room` 테이블, `orders` 컬럼 세 개다. 운영 DB 에는 새 서버를 배포하기 전에 아래 두 파일을 이 순서로 한 번씩 실행한다.

1. `server/db-migration/2026-12-22_product_share_unit_count.sql`
2. `server/db-migration/2026-12-22_split_room.sql`

아래는 두 번째 파일의 내용이다. `01_schema.sql` 에서는 외래 키 때문에 `split_room` 을 `orders` 앞에 둔다.

```sql
CREATE TABLE split_room (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  store_id      BIGINT      NOT NULL,
  product_id    BIGINT      NOT NULL,
  host_id       BIGINT      NOT NULL COMMENT '방장(방을 만든 고객)',
  title         VARCHAR(30) NOT NULL,
  bundle_price  INT         NOT NULL COMMENT '방을 만든 때의 묶음 가격',
  total_count   INT         NOT NULL COMMENT '방을 만든 때의 product.share_unit_count',
  unit_price    INT         NOT NULL COMMENT '묶음 가격 ÷ 낱개 수, 100원 단위로 올림',
  status        VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  delivery_date DATE        NOT NULL COMMENT '배송하는 토요일',
  closes_at     DATETIME    NOT NULL COMMENT '모집 마감. 배송일 0시(금요일 밤 12시)',
  created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_split_room_status (status, delivery_date),
  CONSTRAINT fk_split_room_store   FOREIGN KEY (store_id)   REFERENCES store (id),
  CONSTRAINT fk_split_room_product FOREIGN KEY (product_id) REFERENCES product (id),
  CONSTRAINT fk_split_room_host    FOREIGN KEY (host_id)    REFERENCES users (id),
  CONSTRAINT ck_split_room_status  CHECK (status IN ('OPEN', 'FULL', 'CANCELED')),
  CONSTRAINT ck_split_room_amounts CHECK (total_count >= 2 AND bundle_price > 0 AND unit_price > 0)
) ENGINE=InnoDB;

ALTER TABLE orders
  ADD COLUMN split_room_id BIGINT      NULL COMMENT '소분 주문이면 방 id, 일반 주문은 NULL' AFTER store_id,
  ADD COLUMN delivery_date DATE        NULL COMMENT '배송 날짜. 앱이 보내기 전의 일반 주문은 NULL' AFTER request_note,
  ADD COLUMN delivery_slot VARCHAR(10) NULL COMMENT '배송 시간대. 예: 14-16. 소분 주문은 NULL' AFTER delivery_date,
  ADD CONSTRAINT fk_orders_split_room FOREIGN KEY (split_room_id) REFERENCES split_room (id),
  DROP CHECK ck_orders_cancel_reason,
  ADD CONSTRAINT ck_orders_cancel_reason CHECK (cancel_reason IS NULL OR cancel_reason IN
    ('CUSTOMER', 'ALL_SOLD_OUT', 'ROOM_LEFT', 'ROOM_DELETED', 'ROOM_NOT_FILLED', 'NO_SHOPPER')),
  ADD CONSTRAINT ck_orders_delivery CHECK (
    (split_room_id IS NOT NULL AND delivery_date IS NOT NULL AND delivery_slot IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NULL AND delivery_slot IS NULL)
    OR (split_room_id IS NULL AND delivery_date IS NOT NULL AND delivery_slot IS NOT NULL
        AND delivery_slot IN ('14-16', '16-18', '18-20')));
```

- 방 상태: 모집 중 `OPEN`, 다 참 `FULL`, 닫힘 `CANCELED`(삭제, 마감까지 안 참, 품절, 쇼퍼 없음). `FULL` 에서 `OPEN` 으로는 돌아가지 않는다. `OPEN` 이어도 `closes_at` 이 지났으면 모집이 끝난 방으로 본다(자동 취소가 돌기 전 1분).
- 취소 사유: `ROOM_LEFT` 나가기, `ROOM_DELETED` 방 삭제, `ROOM_NOT_FILLED` 마감까지 안 참, `NO_SHOPPER` 쇼퍼 없음. `OrderCancelReason` 에도 같은 이름을 넣는다.
- 모인 수량과 참여 인원은 저장하지 않는다. 방을 잠근 상태에서 취소되지 않은 주문을 세면 항상 맞다.
- 소분 주문에는 배송 날짜만 있고 시간대는 없다. 일반 주문은 날짜와 시간대가 둘 다 있거나 둘 다 없다. 어긋난 주문은 `ck_orders_delivery` 가 막는다.

## 3. 새 API

모두 고객 전용이다. 방 만들기의 매장 선택은 지금 있는 `GET /api/stores` 를 쓴다.

| 메서드·경로 | 하는 일 | 요청과 응답 |
|---|---|---|
| `GET /api/split-rooms/products` | 나눌 수 있는 상품 전체 | `[{id, name, spec, imageUrl, bundlePrice, bundleCount, unitPrice}]` |
| `GET /api/split-rooms` | 방 목록. 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 닫혔거나 배송일이 지난 방은 뺀다 | `[방]` |
| `GET /api/split-rooms/{roomId}` | 방 상세. 닫힌 방도 `status` 와 함께 준다 | `방` |
| `POST /api/split-rooms` | 방 만들기 | `{title, storeId, productId}` → `방` |
| `DELETE /api/split-rooms/{roomId}` | 방 삭제. 방장의 주문이 있으면 함께 환불한다 | 204 |
| `POST /api/split-rooms/{roomId}/quote` | 수량별 금액. 이미 참여했으면 내 수량까지 더해 고를 수 있는 수량을 보고, 금액도 수량 수정과 같은 방식으로 계산한다 | `{quantity, latitude?, longitude?}` → `{quantity, itemsAmount, serviceFee, deliveryFee, totalAmount, deliveryAvailable, deliveryUnavailableReason}` |
| `POST /api/split-rooms/{roomId}/orders` | 참여(주문) | `{quantity, address, latitude, longitude, requestNote?}` → `{orderId}` |
| `PATCH /api/split-rooms/{roomId}/orders/me` | 수량 수정. 주문에 저장된 수수료율·할인율로 다시 계산하고 배달비는 그대로 둔다 | `{quantity}` → `방` |
| `DELETE /api/split-rooms/{roomId}/orders/me` | 나가기. 주문을 `CANCELED` 로 바꾸고 전액 환불한다 | 204 |
| `GET /api/delivery-slots` | 일반 주문에서 고를 날짜와 시간대. 오늘부터 2주 후까지 요일 제한이 없다. 소분 주문에는 쓰지 않는다 | `[{date, slots: [{id, startTime, endTime, closed}]}]` |

`방` 의 모양. 다른 참여자의 이름과 주소는 넣지 않는다.

```json
{
  "id": 12,
  "title": "라면 한 봉지도 좋아요",
  "status": "OPEN",
  "store": { "id": 1, "name": "코스트코 대구점" },
  "product": {
    "id": 124, "name": "농심 신라면 120g x 30개", "spec": "120g x 30개", "imageUrl": "https://...",
    "bundlePrice": 24990, "bundleCount": 30, "unitPrice": 900
  },
  "memberCount": 3,
  "collectedCount": 24,
  "deliveryFee": 3500,
  "deliveryDate": "2026-12-26",
  "closesAt": "2026-12-26T00:00:00",
  "isHost": false,
  "myOrderId": null,
  "myQuantity": null
}
```

`deliveryFee` 는 지금 참여하면 낼 배달비다. 참여한 뒤 할증이 바뀌면 이미 낸 금액과 다를 수 있으므로, 낸 금액은 주문 상세에서 보여 준다.

새 오류 코드. 앱 `ApiErrorCode` 에도 같은 이름을 넣어야 한다.

| 코드 | HTTP | 언제 |
|---|---|---|
| `SPLIT_ROOM_CLOSED` | 409 | 모집이 끝난 방에 금액 확인·참여·수량 수정·나가기·삭제 |
| `SPLIT_QUANTITY_EXCEEDED` | 409 | 남은 수량보다 많이 고름 |
| `SPLIT_ALREADY_JOINED` | 409 | 이미 참여한 방에 또 주문 |
| `SPLIT_ROOM_HAS_MEMBERS` | 409 | 다른 참여자가 있는 방을 삭제 |
| `DELIVERY_SLOT_CLOSED` | 409 | 마감된 시간대로 주문 |

나머지는 지금 있는 코드를 쓴다. 나눌 수 없는 상품으로 방 만들기는 `INVALID_INPUT`, 방장이 아닌 사람의 삭제는 `FORBIDDEN`, 참여하지 않은 방의 수량 수정·나가기는 `NOT_FOUND`, 20km 밖은 `OUT_OF_DELIVERY_RANGE` 다.

## 4. 고친 코드

| 위치 | 바꾼 것 |
|---|---|
| `PriceCalculator.fee` | 100원 단위 올림(SCRUM-102). 소분 주문도 이 계산을 그대로 쓴다 |
| `POST /api/orders` | `deliveryDate`, `slotId` 를 받아 저장한다. 앱이 보내기 전까지는 없어도 주문된다 |
| `OrderServiceImpl.cancel` | 소분 주문이면 `ORDER_NOT_CANCELABLE` |
| 고객 주문 목록·상세 응답 | `deliveryDate`, `slotId`, `splitRoom {roomId, title, status, collectedCount, totalCount, closesAt}` 추가. 소분 주문은 `slotId` 가, 일반 주문은 `splitRoom` 이 null |
| `ShopperOrderMapper.selectAvailableOrders` | 모집 중인 방의 주문은 빼고, 다 찬 방은 1건만 보여 준다 |
| `ShopperOrderServiceImpl` 의 `getOrder`, `accept` | 모집 중인 방의 주문은 id 를 알아도 열거나 수락할 수 없게 한다 |
| 같은 클래스의 `accept`, `arrive`, `pick`, `soldOut`, `pay`, `depart` | 소분 주문이면 방 전체에 적용한다 |
| 같은 클래스의 `doorDelivered` | 소분 주문이면 `addPickedQuantityToProducts` 를 부르지 않는다 |
| 쇼퍼 주문 목록·상세 응답 | `deliveryDate`, `slotId`, `splitRoom {roomId, title, productName, status, bundlePrice, bundleCount, orders: [{orderId, customerName, quantity, address, distanceFromStoreM, status}]}` 추가. `orders` 는 매장에서 가까운 순이고 `status` 는 방 전체의 주문 상태다. 소분 주문은 `slotId` 가 null 이다 |
| 알림 | 소분 주문을 만들 때는 `notifyNewOrder` 를 부르지 않는다. 방이 다 차면 쇼퍼에게 한 번만 부르고 참여자에게도 알린다. 자동 취소도 참여자에게 알린다. 알림 `type` 은 새로 만들지 않고 `STATUS_CHANGED`, `AUTO_CANCELED` 를 쓴다 |

영수증 요약, 문 앞 사진, 스탬프, 후기는 그대로 둔다. 영수증 요약은 쇼퍼가 연 주문에만 기록된다.

**잠그는 순서.** 참여, 수량 수정, 나가기, 삭제, 자동 취소, 쇼퍼 동작은 모두 `split_room` 행을 먼저 `FOR UPDATE` 로 잠그고, 그다음 주문을 id 순서로 잠근다. 상품과 고객 행은 그 뒤에 이 순서로 잠근다(`OrderPlacer.place`, `doorDelivered`). 순서가 섞이면 두 요청이 서로를 기다리다 실패한다. 방 잠금은 `SplitRoomMapper.lockRoom` 하나만 쓴다.

**트랜잭션 격리 수준.** 방을 잠그는 트랜잭션은 `READ_COMMITTED` 로 연다. MySQL 기본값(`REPEATABLE READ`)은 트랜잭션의 첫 조회 시점을 계속 보여 준다. 쇼퍼 쪽은 방 번호를 알려고 주문을 잠그기 전에 읽으므로, 기본값이면 잠금을 기다리는 동안 바뀐 품목을 못 보고 환불액이 틀린다. 고객 쪽은 방 잠금이 첫 조회라 기본값이어도 맞지만, 앞에 조회가 생겨도 수량을 넘겨 받지 않게 같이 맞춘다.

**수락.** 방을 잠근 뒤 주문마다 `status = 'PLACED' AND shopper_id IS NULL` 일 때만 배정한다. 하나라도 배정되지 않으면 모두 롤백하고 `ORDER_ALREADY_ASSIGNED` 로 답한다.

**자동 취소.** `@Scheduled` 로 1분마다 두 가지 방을 찾는다. `closes_at` 이 지났는데 아직 `OPEN` 인 방은 `ROOM_NOT_FILLED` 로, 배송일 낮 12시가 지났는데 주문이 아직 `PLACED` 인 `FULL` 방은 `NO_SHOPPER` 로 취소한다. 방마다 트랜잭션을 따로 열고, 방을 잠근 뒤 조건을 다시 확인한다. `FULL` 방을 취소하면 `refreshAvailableOrders` 로 쇼퍼의 새 주문 목록도 새로고침한다. 예약 메서드와 `@Transactional` 메서드는 서로 다른 클래스에 둔다. 같은 클래스 안에서 부르면 트랜잭션이 걸리지 않는다.

## 5. 작업 순서와 테스트

새 코드는 `splitroom` 패키지에 있다. 개당 가격, 배송일과 마감, 시간대 마감은 순수 Java 클래스라서 단위 테스트로 확인하고, 현재 시각은 `ClockConfig` 의 `Clock` 빈을 받아 쓴다. 견적 계산과 주문 저장은 `OrderPlacer` 를 일반 주문과 같이 쓴다. 아래 단계는 모두 끝났다.

| 단계 | 할 일 | 테스트로 확인할 것 |
|---|---|---|
| 1 | 수수료 100원 단위 올림(SCRUM-102) | 1,234원이 1,300원이 된다 |
| 2 | 배송 날짜·시간대 | 일반 주문은 2주 안이면 어느 요일이든 된다. 2주를 넘겼거나 마감된 시간대는 거절한다. 날짜 없는 일반 주문은 지금처럼 된다 |
| 3 | 나눌 상품, 방 만들기·목록·상세·삭제 | 연어로는 방을 못 만든다. 금·토에 만든 방은 다음 주 토요일이다. 방장이 아니면 못 지운다 |
| 4 | 참여, 수량 수정, 나가기 | 1개 남은 방에 두 명이 동시에 주문하면 한 명만 된다. 딱 맞게 차면 `FULL` 이 된다. 나가면 전액 환불되고 남은 수량이 늘어난다. 다 찬 뒤에는 수정·나가기·취소가 안 된다. 다른 참여자가 있는 방은 방장도 못 지운다. 모집 중인 방의 주문은 쇼퍼에게 안 보인다 |
| 5 | 자동 취소 | 마감까지 안 찬 방의 주문이 모두 전액 환불된다. 다 찬 방은 배송일 낮 12시까지 수락이 없을 때만 취소된다. 두 번 돌아도 결과가 같다 |
| 6 | 쇼퍼 방 단위 처리 | 두 쇼퍼가 같은 방의 다른 주문을 동시에 수락해도 한 명이 전부 맡는다. 품절이면 모두 취소된다. 출발은 한 번에, 배송 완료는 주문마다 된다. 배송지는 가까운 순이고, 수락 전에는 전체 주소가 안 보인다 |
| 7 | 마무리 | 시연용 방 SQL, 운영 DB 마이그레이션, 명세서, DB 설계, 서버 구조. 방 만들기부터 배달 완료까지 API 로만 잇는 테스트 |

**시연용 방.** `server/db-demo/split_rooms.sql` 을 실행하면 6개만 더 사면 다 차는 신라면 방(24/30), 모집 중인 스팸 방(2/6), 쇼퍼를 기다리는 다 찬 참치 방(10/10)이 생긴다. 배송일은 실행한 날을 기준으로 정해진다. 12/24(목)까지 실행하면 12/26(토) 배송이고, 모집은 금요일 밤 12시에 끝난다. 시드가 아니라서 자동으로 실행되지 않는다.

## 6. 앱에 부탁할 것 (국가희)

1. 방 하나에 상품을 하나만 고르게 한다. 지금은 여러 개를 넣을 수 있지만 수량은 첫 상품만 고른다.
2. 나눌 상품은 `GET /api/split-rooms/products` 에서 받는다. 지금은 이름에 "숫자 x 숫자"가 있는 상품 250개를 보여 준다.
3. 내 방 화면을 1장 규칙에 맞춘다. 수량 수정과 방 삭제는 이미 있고, 아래가 다르다.
   - 방이 다 차면 수량 수정을 막는다. 지금 화면은 "내 수량은 줄일 수 있어요"라고 안내하지만 서버는 `SPLIT_ROOM_CLOSED` 로 거절한다.
   - 나가기 버튼을 넣는다(`DELETE /api/split-rooms/{roomId}/orders/me`). 참여했고 모집 중일 때만 보여 준다.
   - 방장이 0개를 고르면 수량 수정이 아니라 나가기를 부른다. 서버는 1개부터 받는다.
   - 아직 주문하지 않은 방장이 수량을 정하면 소액 주문서로 보낸다. 배송지가 있어야 주문이 된다.
   - 방 삭제는 다른 참여자가 있으면 서버가 `SPLIT_ROOM_HAS_MEMBERS` 로 거절한다. 안내 문구가 필요하다.
   - 방 상태는 남은 수량이 아니라 `status` 로 본다. `OPEN` 모집 중, `FULL` 모집 완료, `CANCELED` 닫힘이다. `OPEN` 이어도 `closesAt` 이 지났으면 모집이 끝난 방이다.
4. 소액 주문서에 배송지 선택을 넣는다. 지금은 주소가 고정 문구다. 저장한 배송지는 `GET /api/addresses` 로 받는다(2026-12-22 추가). 이 API 는 좌표를 주지 않으므로, 앱이 좌표를 구해 주소와 함께 보낸다.
5. 소분 주문 상세에서 "주문 취소"와 "다시 담기"를 숨긴다. 그대로 두면 3봉지 주문이 장바구니에 3묶음으로 담긴다. 접수 안내 문구도 "24/30개 모였어요"처럼 바꾼다.
6. 일반 주문서에서 고른 날짜와 시간대를 주문과 함께 보낸다. 날짜 규칙은 앱과 같다(오늘부터 2주 후까지, 요일 제한 없음, 시작 2시간 전 마감). 달력은 `GET /api/delivery-slots` 가 준 날짜로 그린다.
7. 쇼퍼 앱에 "1묶음을 사서 3·6·9·12개로 나누기" 표시를 넣는다. 영수증 대조도 1묶음 기준이어야 한다. 지금은 주문 수량 3개와 영수증 수량 1개를 비교해 불일치로 나온다. 맡은 주문 목록에는 방의 주문이 각각 한 줄씩 오므로 `splitRoom.roomId` 로 묶어서 보여 준다.
8. 새 오류 코드 5개를 `ApiErrorCode` 에 넣는다. 없으면 "잠시 후 다시 시도해 주세요."로 나온다.
9. 서버 수수료도 100원 단위 올림으로 바뀌었다. `FakeServiceFee.kt` 의 `PriceCalculator.fee` TODO 는 지워도 된다.
10. 쇼퍼 앱의 소분 배달 화면(`SplitDeliveryRepository.kt`)을 지금 있는 쇼퍼 주문 API 에 연결한다. 서버를 이 화면에 맞춰서 새 API 는 없다.
    - 목록은 `GET /api/shopper/orders` 에서 `splitRoom.status` 가 `PAID`, `DELIVERING` 인 방이다. 방의 주문마다 한 줄씩 오고 `splitRoom` 은 모두 같으니 `roomId` 마다 하나만 쓴다. "일반 구매" 탭에서는 `splitRoom` 이 있는 줄을 뺀다.
    - 배송 출발은 `POST /api/shopper/orders/{orderId}/depart` 를 방의 아무 주문 id 로 한 번만 부른다.
    - 문 앞 사진은 `POST /api/shopper/orders/{orderId}/door-delivered` 를 배송지마다 부른다. 마지막 배송지를 마치면 `splitRoom.status` 가 `COMPLETED` 다.
    - 두 동작의 응답에 있는 `splitRoom` 이 바뀐 방이다.
    - 앱의 `stops` 는 `splitRoom.orders`, `delivered` 는 그 주문의 `status` 가 `COMPLETED` 인지다. `storeName` 은 주문에 있다. `timeSlot` 은 없앤다(11번). 나머지는 이름이 같다.
11. 소분 주문 화면에서 배송 시간대를 없앤다. 서버는 소분 주문의 시간대를 받지 않는다. 앱이 `slotId` 를 보내도 오류 없이 무시한다. 일반 주문서의 날짜와 시간대 선택은 그대로 둔다.
    - 소액 주문서(`SmallOrderScreens.kt`): "배송 시간" 제목, 시간대 목록(`SlotRow`), "배송 시간을 선택해 주세요" 안내를 없애고 결제 버튼을 바로 보여 준다. 맨 위 날짜 문구는 방의 `deliveryDate` 로 만든다.
    - 고객 앱 자료형(`GroupBuy.kt`): `SplitTimeSlot`, `SmallCheckoutInfo.slots`, `placeSmallOrder` 의 `slotId` 를 없앤다.
    - 쇼퍼 앱 배송지 줄(`ShopperTabs.kt` 의 `SplitStopRow`): "매장에서 1.0km · 16:00–18:00 배송"에서 거리만 남기고 `SplitDeliveryStop.timeSlot` 을 없앤다.
    - 두 앱의 가짜 저장소(`FakeGroupBuyRepository.kt`, `FakeSplitDeliveryRepository.kt`), 테스트(`GroupBuyCreateTest.kt`), 미리보기와 화면 PNG 도 같이 고친다.

## 7. 이번에 하지 않는 것

- 참여 인원 상한. 30개짜리 방에 30명이 1개씩 주문하면 쇼퍼 한 명이 30집을 돌게 된다.
- 방 제목 수정, 방장 넘기기, 참여자 내보내기. 방장이 나가도 방은 남고, 다른 참여자가 없으면 방장이 지울 수 있다.
- 참여한 뒤 주소 바꾸기. 모집 중이면 나갔다가 다시 참여한다.
- 일반 주문에서 시간대마다 받는 주문 수 제한.
