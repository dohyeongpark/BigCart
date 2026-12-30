# BigCart 소분 구매 서버 작업

2026-12-22 정리. 이 문서는 소분 구매의 규칙, 서버 API, 앱 연결을 적는다. **서버 작업(5장)과 앱 연결(6장)이 끝났다.** 방 하나에 상품을 여러 개 담는 변경(5장 8단계)은 아직 배포하지 않았다. 배포할 때는 2장의 순서를 지켜야 한다.

- 앱 쪽 기준: `master` `a09024b`(2026-12-22) 의 `android/customer/.../data/groupbuy/GroupBuy.kt`, `android/customer/GROUP_BUY_PROGRESS.md`
- 진행표가 기준으로 적은 `docs/figma/화면별_상호작용.md` 는 어느 브랜치에도 없어서 보지 못했다.

## 1. 규칙

**방**

- 고객만 만들고 참여한다. 매장은 코스트코 대구점과 대구혁신도시점이다.
- 방 하나에 서로 다른 상품을 1~5개 담고, 상품마다 한 묶음을 나눈다(2026-12-22 결정). `TODO:` 5개는 임시로 정한 상한이다.
- `product.share_unit_count` 에 값이 있는 상품만 나눌 수 있다(36개). 방장은 개수를 입력하지 않는다.
- 제목은 30자까지다. 비우면 "함께 나눠요"로 넣는다.
- 인원 제한은 없다. **모든 상품**의 모인 수량이 낱개 수와 같아져야 다 찬 방이다. 하나라도 덜 차면 모집 중이다.
- 참여 인원은 주문한 사람만 센다. 방장도 주문해야 1명이라서 새 방은 0명이다.
- 방 삭제는 방장만, 모집 중이고 다른 참여자가 없을 때만 할 수 있다. 방장이 주문했으면 전액 환불한다.

**금액**

- 개당 가격 = 묶음 가격 ÷ 낱개 수, 100원 단위로 올림. 방을 만든 때의 값으로 고정하고, 올려서 남는 차액은 돌려주지 않는다.
- 대행 수수료와 배달비는 참여자마다 일반 주문과 같은 규칙으로 낸다. 수수료는 상품 금액의 10%에 등급 할인을 적용하고 100원 단위로 올린다. 배달비는 3,500원이고 할증이 켜지면 4,500원이다. 수수료율과 배달비는 `app_setting` 에서 읽는다.
- 예: 신라면(24,990원, 30개)은 개당 900원이다. 등급 할인이 없는 고객이 3개를 사면 상품 2,700원 + 수수료 300원 + 배달비 3,500원 = 6,500원이다.

**참여**

- 방의 상품 가운데 필요한 것만 골라 산다. 한 개 이상은 골라야 한다. 배달비는 상품 수와 상관없이 한 번만 낸다.
- 주문(모의 결제)하면 참여한다. 한 사람은 한 방에 주문을 하나만 가질 수 있다. 나갔으면 다시 참여할 수 있다.
- 장바구니에 담아 둔 수량은 맡아 두지 않는다. 주문하는 순간 남은 수량을 확인한다.
- 참여 요청에는 고객이 금액 확인에서 본 결제 금액(`expectedAmount`)을 함께 보낸다(2026-12-28 추가). 그사이 수수료율·배달비 설정이나 등급이 바뀌어 서버가 계산한 금액과 다르면 주문하지 않고 `ORDER_AMOUNT_CHANGED` 로 답한다. 앱은 금액을 다시 받아 보여 주고, 고객이 다시 눌러야 참여한다. 안 보내면 비교하지 않는다(옛 앱). 일반 주문과 같은 규칙이다.
- 수량 수정에는 본 금액을 받지 않는다. 주문에 저장해 둔 수수료율·할인율·배달비와 방의 고정 단가로 다시 계산하므로, 수량이 같으면 금액 확인에서 본 금액과 늘 같다.
- 금액 확인·참여·수량 수정 요청의 품목(`items`)은 방의 상품 수 상한과 같은 5개까지 받는다(2026-12-28 추가). 넘으면 방을 찾거나 잠그기 전에 `INVALID_INPUT` 으로 거절한다.
- 모집 중에는 수량을 고치거나 나갈 수 있다. 나가면 전액 환불한다. 방장은 나갈 수 없고, 다른 참여자가 없을 때 방을 삭제해서만 빠진다(2026-12-23 변경).
- 방이 다 차면 수량 수정도 나가기도 할 수 없다. 주문 취소 API 는 소분 주문이면 언제나 거절한다.

**배송일과 마감**

- 배송일은 방을 만든 날의 2일 뒤부터 처음 오는 토요일이다. 모집은 그 전날인 금요일 밤 12시에 끝난다. 12/24(목)에 만들면 12/26(토), 12/25(금)에 만들면 1/2(토)에 배송한다.
- 마감까지 상품이 하나라도 안 차면 방의 주문을 모두 자동 취소하고 전액 환불한다.
- 다 찼는데 배송일 낮 12시까지 수락한 쇼퍼가 없어도 모두 자동 취소하고 전액 환불한다. 다 찬 방은 고객이 취소할 수 없어서, 그대로 두면 돈을 돌려받을 길이 없다.
- 소분 주문은 배송 시간대를 정하지 않는다(2026-12-22 결정). 고객과 쇼퍼에게는 배송일만 보여 준다.

**쇼퍼**

- 다 찬 방만 보인다. 새 주문 목록에는 방마다 1건만 보여 준다(주문 id 가 가장 작은 것).
- 한 건을 수락하면 그 방의 주문을 모두 맡는다. 매장 도착·담기·품절·결제 완료·배송 출발은 한 번 누르면 방 전체에 적용하고, 문 앞 사진은 주문마다 찍는다.
- 배송지는 매장에서 가까운 순으로 보여 준다. 수락 전에는 동네만 보이고, 전체 주소와 거리는 수락한 뒤에 보인다. 배달을 마친 배송지는 다시 동네만 보인다.
- 쇼퍼에게는 방의 상품이 상품마다 1묶음으로 보인다. 담음과 품절은 상품마다 누른다.
- 한 상품이 품절이면 그 상품 금액만 환불하고 나머지는 그대로 배달한다. 산 상품이 모두 품절된 사람의 주문은 취소하고 전액 환불한다. 모든 주문이 취소되면 방도 닫힌다. 일반 주문의 품절 규칙과 같다.
- 배송일 전에도 장보기를 시작할 수 있다(12/24 시연 때문).

**그 밖**

- 주문 상태는 새로 만들지 않는다. 앱은 모르는 상태값이 하나라도 오면 주문 목록 전체를 읽지 못한다. 방이 차기를 기다리는 주문은 `PLACED` 다.
- 스탬프는 일반 주문처럼 받은 주문마다 1개다.
- "많이 주문한 순" 집계(`product.total_order_count`)에는 넣지 않는다. 낱개 수량이 묶음 수량과 섞이면 순위가 틀어진다.

## 2. DB

바뀐 것은 `product.share_unit_count` 컬럼, `split_room`·`split_room_product` 테이블, `orders` 컬럼 세 개다. 운영 DB 에는 아래 순서로 한 번씩 실행한다.

| 순서 | 할 일 | 상태 |
|---|---|---|
| 1 | `server/db-migration/2026-12-22_product_share_unit_count.sql` | 2026-12-22 실행함 |
| 2 | `server/db-migration/2026-12-22_split_room.sql` | 2026-12-22 실행함 |
| 3 | `server/db-migration/2026-12-22_split_room_product.sql`: 새 테이블을 만들고 지금 있는 방의 상품을 옮긴다 | 남음 |
| 4 | 새 서버 배포(`master` 에 푸시) | 남음 |
| 5 | `server/db-migration/2026-12-22_split_room_product_cleanup.sql`: 3과 4 사이에 생긴 방을 옮기고 옛 컬럼을 지운다 | 남음 |
| 6 | 고객·쇼퍼 앱 새로 설치 | 남음 |

- 3을 실행하지 않고 4를 하면 소분 방 API 가 모두 실패한다. 5를 4보다 먼저 하면 옛 서버가 주문 목록을 읽지 못한다.
- 3과 5 사이에는 방을 만들지 않는 것이 좋다. 그사이 옛 서버가 만든 방은 상품이 없어서 5를 실행할 때까지 새 서버의 목록에 문제가 생긴다.
- 방 API 의 응답 모양이 바뀌어서, 6을 하기 전의 앱은 새 서버의 소분 방을 읽지 못한다. 쇼퍼 앱도 목록에 소분 주문이 있으면 새 주문 목록을 읽지 못한다.

`split_room_product` 는 방의 상품과 방을 만든 때의 가격을 담는다.

```sql
CREATE TABLE split_room_product (
  id            BIGINT NOT NULL AUTO_INCREMENT,
  split_room_id BIGINT NOT NULL,
  product_id    BIGINT NOT NULL,
  bundle_price  INT    NOT NULL COMMENT '방을 만든 때의 묶음 가격',
  bundle_count  INT    NOT NULL COMMENT '방을 만든 때의 product.share_unit_count',
  unit_price    INT    NOT NULL COMMENT '묶음 가격 ÷ 낱개 수, 100원 단위로 올림',
  ...
);  -- (split_room_id, product_id) 는 하나뿐이다
```

아래는 2번 파일의 내용이다. `split_room` 의 `product_id`, `bundle_price`, `total_count`, `unit_price` 는 위 테이블로 옮겨서 5번에서 지운다. `01_schema.sql` 에서는 외래 키 때문에 `split_room` 을 `orders` 앞에 둔다.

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
- 모인 수량과 참여 인원은 저장하지 않는다. 방을 잠근 상태에서 취소되지 않은 주문의 품목을 상품마다 세면 항상 맞다.
- 참여자의 주문에는 고른 상품마다 `order_item` 이 한 줄씩 생긴다.
- 소분 주문에는 배송 날짜만 있고 시간대는 없다. 일반 주문은 날짜와 시간대가 둘 다 있거나 둘 다 없다. 어긋난 주문은 `ck_orders_delivery` 가 막는다.

## 3. 새 API

모두 고객 전용이다. 방 만들기의 매장 선택은 지금 있는 `GET /api/stores` 를 쓴다.

| 메서드·경로 | 하는 일 | 요청과 응답 |
|---|---|---|
| `GET /api/split-rooms/products` | 나눌 수 있는 상품 전체 | `[{id, name, spec, imageUrl, bundlePrice, bundleCount, unitPrice}]` |
| `GET /api/split-rooms` | 방 목록. 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 닫혔거나 배송일이 지난 방은 뺀다. 내 방(방장이거나 참여한 방)은 첫 응답에 모두 주고, 그 밖의 방은 `size` 건(기본 50, 최대 100, 1 미만은 400)씩 준다. 다음 묶음은 앞에서 받은 마지막 방(내 방 제외)의 `status`·`id` 를 `afterStatus`·`afterId` 로 함께 보낸다(2026-12-28) | `?size&afterStatus&afterId` → `[방]` |
| `GET /api/split-rooms/{roomId}` | 방 상세. 닫힌 방도 `status` 와 함께 준다 | `방` |
| `POST /api/split-rooms` | 방 만들기 | `{title, storeId, productIds: [1~5개]}` → `방` |
| `DELETE /api/split-rooms/{roomId}` | 방 삭제. 방장의 주문이 있으면 함께 환불한다 | 204 |
| `POST /api/split-rooms/{roomId}/quote` | 수량별 금액. 이미 참여했으면 내 수량까지 더해 고를 수 있는 수량을 보고, 금액도 수량 수정과 같은 방식으로 계산한다. `items` 는 5개까지 | `{items: [{productId, quantity}], latitude?, longitude?}` → `{items: [{productId, quantity, unitPrice, amount}], itemsAmount, serviceFee, deliveryFee, totalAmount, deliveryAvailable, deliveryUnavailableReason}` |
| `POST /api/split-rooms/{roomId}/orders` | 참여(주문). `items` 는 5개까지. `expectedAmount`(금액 확인의 `totalAmount`)를 보냈는데 서버가 계산한 금액과 다르면 주문하지 않고 `ORDER_AMOUNT_CHANGED` | `{items: [{productId, quantity}], address, latitude, longitude, requestNote?, expectedAmount?}` → `{orderId}` |
| `PATCH /api/split-rooms/{roomId}/orders/me` | 수량 수정. 주문에 저장된 수수료율·할인율로 다시 계산하고 배달비는 그대로 둔다. `items` 는 최종 수량이고(5개까지), 뺀 상품은 사지 않는다 | `{items: [{productId, quantity}]}` → `방` |
| `DELETE /api/split-rooms/{roomId}/orders/me` | 나가기. 주문을 `CANCELED` 로 바꾸고 전액 환불한다. 방장은 `FORBIDDEN` | 204 |
| `GET /api/delivery-slots` | 일반 주문에서 고를 날짜와 시간대. 오늘부터 2주 후까지 요일 제한이 없다. 소분 주문에는 쓰지 않는다 | `[{date, slots: [{id, startTime, endTime, closed}]}]` |

`방` 의 모양. 다른 참여자의 이름과 주소는 넣지 않는다.

```json
{
  "id": 12,
  "title": "라면 한 봉지도 좋아요",
  "status": "OPEN",
  "store": { "id": 1, "name": "코스트코 대구점" },
  "products": [
    {
      "product": {
        "id": 124, "name": "농심 신라면 120g x 30개", "spec": "120g x 30개", "imageUrl": "https://...",
        "bundlePrice": 24990, "bundleCount": 30, "unitPrice": 900
      },
      "collectedCount": 24,
      "myQuantity": 0
    }
  ],
  "memberCount": 3,
  "deliveryFee": 3500,
  "deliveryDate": "2026-12-26",
  "closesAt": "2026-12-26T00:00:00",
  "isHost": false,
  "myOrderId": null
}
```

`myQuantity` 는 내가 고른 낱개 수이고, 고르지 않았으면 0이다.

`deliveryFee` 는 지금 참여하면 낼 배달비다. 참여한 뒤 할증이 바뀌면 이미 낸 금액과 다를 수 있으므로, 낸 금액은 주문 상세에서 보여 준다.

새 오류 코드. 앱 `ApiErrorCode` 에도 같은 이름을 넣어야 한다.

| 코드 | HTTP | 언제 |
|---|---|---|
| `SPLIT_ROOM_CLOSED` | 409 | 모집이 끝난 방에 금액 확인·참여·수량 수정·나가기·삭제 |
| `SPLIT_QUANTITY_EXCEEDED` | 409 | 남은 수량보다 많이 고름 |
| `SPLIT_ALREADY_JOINED` | 409 | 이미 참여한 방에 또 주문 |
| `SPLIT_ROOM_HAS_MEMBERS` | 409 | 다른 참여자가 있는 방을 삭제 |
| `DELIVERY_SLOT_CLOSED` | 409 | 마감된 시간대로 주문 |

나머지는 지금 있는 코드를 쓴다. 나눌 수 없는 상품이나 6개 이상으로 방 만들기, 같은 상품을 두 번 넣거나 방에 없는 상품을 고르는 것, 아무것도 고르지 않는 것, 금액 확인·참여·수량 수정에 품목(`items`)을 6개 이상 보내는 것은 `INVALID_INPUT`, 방장이 아닌 사람의 삭제와 방장의 나가기는 `FORBIDDEN`, 참여하지 않은 방의 수량 수정·나가기는 `NOT_FOUND`, 20km 밖은 `OUT_OF_DELIVERY_RANGE`, 참여할 때 보낸 `expectedAmount` 가 서버가 계산한 금액과 다른 것은 `ORDER_AMOUNT_CHANGED` 다.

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
| 쇼퍼 주문 목록·상세 응답 | `deliveryDate`, `slotId`, `splitRoom {roomId, title, status, products: [{productId, productName, bundlePrice, bundleCount}], orders: [{orderId, customerName, items: [{productId, productName, quantity}], address, distanceFromStoreM, status}]}` 추가. 품절된 상품과 품절로 취소된 주문은 빠진다(모두 취소되면 주문은 남긴다). 상세의 `items` 와 금액은 연 주문이 아니라 방 전체의 것이다. 상품마다 1묶음이고 가격은 묶음 가격이다. `orders` 는 매장에서 가까운 순이고 `status` 는 방 전체의 주문 상태다. 소분 주문은 `slotId` 가 null 이다 |
| 알림 | 소분 주문을 만들 때는 `notifyNewOrder` 를 부르지 않는다. 방이 다 차면 쇼퍼에게 한 번만 부르고 참여자에게도 알린다. 자동 취소도 참여자에게 알린다. 알림 `type` 은 새로 만들지 않고 `STATUS_CHANGED`, `AUTO_CANCELED` 를 쓴다. 방이 바뀌면(참여·수량 수정·나가기·자동 취소·품절 취소) 그 방의 방장과 참여자 기기에만 화면 갱신용 FCM `{type: SPLIT_ROOM_CHANGED, roomId}` 를 보낸다(2026-12-22 추가, 2026-12-30 에 모든 고객에서 그 방의 고객으로 좁힘). 바꾼 본인과 같은 일로 알림을 받는 고객에게는 보내지 않고, 방 만들기·삭제와 수량이 그대로인 수정에는 보내지 않는다. 제목이 없고 알림함에 남지 않는다. 방에 없는 고객은 앱의 10초 갱신으로 본다 |

영수증 요약, 문 앞 사진, 스탬프, 후기는 그대로 둔다. 영수증 요약은 쇼퍼가 연 주문에만 기록된다.

**잠그는 순서.** 참여, 수량 수정, 나가기, 삭제, 자동 취소, 쇼퍼 동작은 모두 `split_room` 행을 먼저 `FOR UPDATE` 로 잠그고, 그다음 주문을 id 순서로 잠근다. 상품과 고객 행은 그 뒤에 이 순서로 잠근다(`OrderPlacer.place`, `doorDelivered`). 순서가 섞이면 두 요청이 서로를 기다리다 실패한다. 방 잠금은 `SplitRoomMapper.lockRoom` 하나만 쓴다.

**잠그기 전 확인.** 수량 수정, 나가기, 삭제는 잠그지 않는 조회로 자격을 먼저 본다(삭제는 방장인지, 수량 수정과 나가기는 모집 중인 방에 참여했는지). 통과했을 때만 방을 잠그고 같은 확인을 다시 한다. 자격이 없는 고객이 남의 방 번호로 불러도 그 방은 잠기지 않는다. 참여는 누구나 할 수 있고 남은 수량을 세야 해서 먼저 잠근다.

**트랜잭션 격리 수준.** 방을 잠그는 트랜잭션은 `READ_COMMITTED` 로 연다. MySQL 기본값(`REPEATABLE READ`)은 트랜잭션의 첫 조회 시점을 계속 보여 준다. 쇼퍼 쪽은 방 번호를 알려고 주문을 잠그기 전에 읽으므로, 기본값이면 잠금을 기다리는 동안 바뀐 품목을 못 보고 환불액이 틀린다. 고객 쪽도 수량 수정, 나가기, 삭제가 자격을 확인하려고 방을 잠그기 전에 읽으므로 같다.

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
| 8 | 방 하나에 상품 여러 개 | 상품 하나만 다 차면 모집 중이고, 모두 차면 `FULL` 이 된다. 고르지 않은 상품도 쇼퍼가 장본다. 한 상품만 품절이면 그것만 환불하고, 그것만 산 사람의 주문만 취소한다 |

**시연용 방.** `server/db-demo/split_rooms.sql` 을 실행하면 6개만 더 사면 다 차는 신라면 방(24/30), 모집 중인 스팸·참치 방(상품 2개, 2/6과 3/10), 쇼퍼를 기다리는 다 찬 참치 방(10/10)이 생긴다. 배송일은 실행한 날을 기준으로 정해진다. 12/24(목)까지 실행하면 12/26(토) 배송이고, 모집은 금요일 밤 12시에 끝난다. 시드가 아니라서 자동으로 실행되지 않는다.

## 6. 앱 연결 (2026-12-22)

고객 앱과 쇼퍼 앱을 서버 API 에 연결했다(국가희, `360428d`). 그 위에 방 하나에 상품을 여러 개 담는 변경(5장 8단계)을 얹었다. 가짜 저장소는 테스트와 서버 없이 화면을 볼 때만 쓴다.

**고객 앱** (`RemoteGroupBuyRepository`, `GroupBuyTab.kt`, `SmallOrderScreens.kt`)

- 방 만들기에서 상품을 5개까지 더하고, 잘못 고른 것은 뺀다.
- 방 목록과 상세는 상품마다 모인 수량을 보여 준다. 상품이 여러 개인 방에서는 사지 않을 상품을 0개로 둔다. 모두 0개면 담을 수 없다.
- 상품이 하나인 방의 화면은 전과 같다.
- 방 목록은 내 방 전부와 그 밖의 방 50건을 먼저 받고, 목록을 끝까지 내리면 다음 50건을 이어 붙인다(2026-12-28). 10초마다 또는 `SPLIT_ROOM_CHANGED` 신호로 다시 받을 때는 이어 받은 만큼을 처음부터 다시 읽어서, 내려가서 보던 방이 사라지지 않는다. 필터 칩의 개수는 지금까지 받은 수이고 더 있으면 `+` 를 붙인다.

**쇼퍼 앱** (`SplitRooms.kt`, `RemoteSplitDeliveryRepository`, `ShopperOrderScreen.kt`)

- 품목은 서버가 준 대로 상품마다 1묶음이다. 영수증 대조와 결제 금액도 이 값을 쓴다.
- 상품이 여러 개면 참여자마다 무엇을 몇 개씩 나누는지 상품 이름과 함께 보여 준다.
- 한 상품만 품절 처리할 때는 방이 취소되지 않는다고 구분해 안내한다.

**남은 것**

- 서버에 더 필요한 것은 `docs/archive/BigCart 소분 구매 서버 요청.md` 에 있다.
- 응답 모양이 바뀌어서 예전 앱은 새 서버의 방을 읽지 못한다. 배포한 뒤 앱을 다시 설치해야 한다.

## 7. 이번에 하지 않는 것

- 참여 인원 상한. 30개짜리 방에 30명이 1개씩 주문하면 쇼퍼 한 명이 30집을 돌게 된다.
- 방 제목 수정, 방장 넘기기, 참여자 내보내기. 방장은 나갈 수 없고(2026-12-23 변경), 다른 참여자가 없으면 방을 지울 수 있다.
- 참여한 뒤 주소 바꾸기. 모집 중이면 나갔다가 다시 참여한다.
- 일반 주문에서 시간대마다 받는 주문 수 제한.
