# 주문과 알림의 양방향 의존을 한 방향으로 바꾸기

- Jira: 기록 없음 (관련: 기능 경계 정리, SCRUM-29 FCM 발송·알림함)
- 커밋: 문서와 같은 커밋
- 날짜: 2026-12-31

## 배경

주문 상태가 바뀌면 고객에게 알림이 간다. 접수는 "주문이 접수됐어요", 배송은 "배송을 시작했어요", 완료는 "배달이 완료됐어요"처럼 상태마다 문구가 정해져 있다.

이 문구를 고르는 일이 알림 쪽에 있었다. `NotificationService.notifyOrderStatus(orderId, OrderStatus)` 가 `order.domain.OrderStatus` 를 받아 `NotificationServiceImpl.statusMessage` 에서 제목과 본문을 골랐다. 주문(`OrderServiceImpl`)뿐 아니라 쇼퍼(`ShopperOrderServiceImpl`)와 소분 방(`SplitRoomServiceImpl`)도 이 메서드를 불렀다.

그래서 의존이 양쪽이었다.

- `order` → `notification`: 주문이 접수·취소되면 `NotificationService` 에 알림을 맡긴다. 쇼퍼와 소분 방도 같다.
- `notification` → `order`: 알림이 고객 문구를 고르려고 `OrderStatus` 이름을 본다.

`docs/BigCart 서버 구조.md` 의 관계 5번과 25번이 이 쌍이다. 2026-12-31 기능 경계 정리 뒤에도 이 쌍만 남아 있었다.

알림은 주문·쇼퍼·소분 방·회원권·후기가 같이 쓰는 기능이다. 그런데 주문 상태 이름을 알고 있으면, 상태를 하나 더하거나 이름을 바꿀 때 알림 코드도 같이 고쳐야 한다. 알림만 따로 시험하기도 어렵다. `NotificationService` 를 보려면 주문 상태 타입이 따라온다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 고객 문구를 고르는 곳 | `NotificationServiceImpl.statusMessage(OrderStatus)` | `order.domain.OrderStatusNotice` |
| 알림이 받는 값 | 주문 번호와 `OrderStatus` | 받는 사람, 종류(`STATUS_CHANGED`), 제목, 본문, 주문 번호 |
| `notification` 의 `order` import | `NotificationService`, `NotificationServiceImpl` | 없음 |
| 패키지 관계 | `order` ↔ `notification` (5·25) | `order` → `notification` 만 (5). 쇼퍼·소분 방도 문구를 골라 `notify` 를 부름 |
| 고객이 보는 문구·종류·받는 사람 | 상태별 문구, `STATUS_CHANGED`, 그 주문 고객 | 같음 |
| 알림함 저장과 FCM | 같은 트랜잭션에 저장, 커밋 뒤 FCM | 같음 |

호출한 곳은 세 군데다.

| 호출 | 언제 | 넘기던 상태 |
| --- | --- | --- |
| `OrderServiceImpl` | 일반 주문 접수, 고객 취소 | `PLACED`, `CANCELED` |
| `ShopperOrderServiceImpl` | 수락, 매장 도착, 결제, 배송 출발, 문 앞 완료 | `ASSIGNED`, `SHOPPING`, `PAID`, `DELIVERING`, `COMPLETED` |
| `SplitRoomServiceImpl.cancelMyOrder` | 소분 방에서 나가 주문이 취소될 때 | `CANCELED` |

품절·전 품목 품절·소분 방이 다 찼을 때의 알림은 원래부터 부르는 쪽이 `notify` 에 제목과 본문을 넘겼다. 이번에는 상태 알림만 그 방식에 맞췄다.

## 이렇게 정한 이유

방법은 두 가지를 봤다.

1. **문구 선택을 주문 쪽으로 옮긴다.** 알림은 무엇을 보낼지만 받는다. 지금 코드에서 한 일.
2. **주문은 "상태가 바뀌었다"만 알리고, 알림이 그 소식을 듣는다.** Spring 이벤트를 쓰는 방법. 이번에는 코드에 넣지 않았다.

1번을 고른 이유는 지금 필요한 일이 양방향 의존을 끊는 것이고, 알림을 받는 쪽이 아직 알림 하나이기 때문이다. 호출 순서가 코드에 그대로 남아서, 주문 저장 다음에 알림을 맡긴다는 흐름을 따라가기 쉽다. 알림함은 주문과 같은 트랜잭션에 넣고, FCM 은 커밋 뒤에 보내는 기존 규칙도 `NotificationServiceImpl.notify` 가 그대로 지킨다.

이벤트로 끊으면 주문은 알림을 몰라도 된다. 대신 알림함 저장 시점, 실패했을 때 주문을 되돌릴지, 흐름을 어디서 찾을지를 새로 정해야 한다. 그 내용은 아래 2번 방법에 적어 두었다.

## 구조

| 위치 | 내용 |
| --- | --- |
| `OrderStatusNotice` | 상태마다 고객 알림 제목·본문. 예전 `statusMessage` 와 같은 문구 |
| `OrderServiceImpl.notifyCustomerStatus` | 문구를 골라 `NotificationService.notify` 호출 |
| `ShopperOrderServiceImpl.notifyCustomerStatus` | 같음. 고객 번호는 잠근 주문 행의 `customerId` |
| `SplitRoomServiceImpl.cancelMyOrder` | 나간 고객에게 취소 문구를 `notify` 로 맡김 |
| `NotificationService` / `NotificationServiceImpl` | `notifyOrderStatus` 와 `OrderStatus` import 삭제 |
| `FeatureBoundaryTest` | `notification` 패키지는 `order` 패키지에 기대지 않는다 |

`notification` 매퍼는 화면 갱신 신호(`refreshOrder`)를 보낼 때 `orders.customer_id` 를 SQL 로 읽는다. Java 가 `order` 패키지를 import 하는 것과는 다르다. `FeatureBoundaryTest` 는 Java 의존만 본다.

## 2번 방법: 주문은 알리고, 알림은 듣는다

지금은 주문 코드가 알림 서비스를 직접 부른다. 이벤트 방식은 그 호출을 없앤다.

주문 처리가 "이 주문의 상태가 이렇게 바뀌었다"는 소식만 서버 안에 던진다. Spring 에서는 `ApplicationEventPublisher.publishEvent(...)` 로 보낸다. 알림 쪽에는 그 소식을 받는 메서드를 하나 두고, `@TransactionalEventListener(phase = AFTER_COMMIT)` 을 붙인다. 이 표시가 있으면 주문 트랜잭션이 **커밋된 뒤에만** 그 메서드가 실행된다. 주문이 롤백되면 소식은 버려지고, 알림도 나가지 않는다.

흐름만 보면 이렇다.

1. 고객이 주문하거나 쇼퍼가 한 단계를 진행한다.
2. 주문 상태를 바꾸고 커밋한다.
3. 커밋이 끝난 뒤에 알림 리스너가 소식을 받는다.
4. 리스너가 고객에게 알림을 저장하고 푸시를 보낸다.

주문 코드는 알림 클래스 이름을 몰라도 된다. 나중에 같은 소식을 듣는 기능을 더 붙이기도 쉽다.

### 코드 스케치 (넣지 않은 방법)

```java
// order 쪽. 알림 서비스를 부르지 않고 소식만 보낸다.
public record OrderStatusChanged(long orderId, long customerId, OrderStatus status) {}

// 상태를 바꾼 뒤
events.publishEvent(new OrderStatusChanged(orderId, customerId, next));

// notification 쪽
@Component
class OrderStatusNotificationListener {
    private final NotificationService notifications;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(OrderStatusChanged event) {
        OrderStatusNotice notice = OrderStatusNotice.of(event.status());
        notifications.notify(event.customerId(), NotificationType.STATUS_CHANGED,
                notice.title(), notice.body(), event.orderId());
    }
}
```

스케치에서도 문구는 `OrderStatusNotice` 가 고른다. 이벤트에 `OrderStatus` 를 실으면 알림이 다시 주문 상태 이름을 보게 되므로, 소식에는 제목·본문을 실거나 주문 쪽 문구 클래스를 리스너가 읽게 해야 한다. 후자는 `notification` → `order` Java 의존이 다시 생긴다.

### 두 흐름 비교

```mermaid
flowchart TB
    subgraph one["1번: 부르는 쪽이 문구를 고른다"]
        A1[주문 상태 변경] --> A2[OrderStatusNotice 로 문구 선택]
        A2 --> A3["NotificationService.notify"]
        A3 --> A4[같은 트랜잭션에 알림함 저장]
        A4 --> A5[커밋]
        A5 --> A6[커밋 뒤 FCM]
    end

    subgraph two["2번: 커밋 뒤 이벤트를 듣는다"]
        B1[주문 상태 변경] --> B2["publishEvent(상태 변경)"]
        B2 --> B3[커밋]
        B3 --> B4["AFTER_COMMIT 리스너"]
        B4 --> B5[알림함 저장]
        B5 --> B6[FCM]
    end
```

### 2번을 넣을 때 조심할 점

**알림함 저장 시점.** 지금 규칙은 알림함을 주문과 같은 트랜잭션에 넣는 것이다. 주문 INSERT 가 실패하면 알림 행도 없다. `AFTER_COMMIT` 리스너에서 알림함을 저장하면, 주문은 이미 커밋된 뒤다. 알림 저장이 실패해도 주문은 남는다. 반대로 주문은 성공했는데 알림함만 비는 경우가 생긴다. 지금처럼 맞추려면 알림함 저장은 커밋 전(`BEFORE_COMMIT`)에 하고, FCM 만 커밋 뒤에 보내야 한다. `AFTER_COMMIT` 하나에 저장과 발송을 같이 넣으면 지금 동작과 달라진다.

**실패 처리.** 지금은 `notify` 가 주문 트랜잭션 안에서 알림함을 넣다가 실패하면 주문도 롤백된다. 커밋 뒤 리스너가 실패하면 주문은 이미 확정이다. 그때 다시 넣을지, 로그만 남길지, 고객에게는 주문 상세로 상태를 보여 줄지를 정해야 한다. FCM 실패는 지금도 요청을 실패시키지 않고 알림함에만 남긴다. 그 부분은 이벤트와 별개다.

**흐름 추적.** 직접 호출은 `OrderServiceImpl.createOrder` 에서 `notify` 로 바로 이어진다. 이벤트는 발행과 수신이 다른 클래스에 있어서, "이 알림이 어디서 왔지"를 찾을 때 리스너와 이벤트 타입을 같이 봐야 한다. 테스트도 주문 서비스만 부르면 리스너가 도는지, 커밋 뒤에 도는지까지 확인해야 한다.

## 두 방법 비교

| 기준 | 1번: 문구를 주문 쪽으로 옮김 | 2번: 커밋 뒤 이벤트 |
| --- | --- | --- |
| 복잡도 | 호출은 그대로이고, 문구 클래스만 옮긴다 | 이벤트 타입, 발행, 리스너, 트랜잭션 단계가 늘어난다 |
| 결합 | `order` → `notification` 은 남는다. `notification` 은 `order` 를 모른다 | 주문은 알림 서비스를 몰라도 된다. 소식 타입을 어디에 둘지가 새 결합이 된다 |
| 트랜잭션·일치 | 알림함은 주문과 같이 커밋되거나 같이 롤백된다. FCM 은 커밋 뒤 | `AFTER_COMMIT` 만 쓰면 알림함 저장이 주문 커밋 뒤로 밀린다. 맞추려면 단계를 나눠야 한다 |
| 테스트 | 문구는 `OrderStatusNoticeTest`, 경계는 `FeatureBoundaryTest`, 실제 알림은 기존 통합 테스트 | 리스너가 커밋 뒤에만 도는지, 롤백이면 안 도는지까지 따로 봐야 한다 |
| 디버깅 | 호출 스택이 주문 → 알림으로 이어진다 | 발행 지점과 리스너를 같이 찾아야 한다 |
| 듣는 쪽이 늘어날 때 | 주문 코드가 알림 말고 다른 기능도 직접 부르게 된다 | 같은 소식을 듣는 클래스를 더하면 된다. 주문 코드는 그대로다 |

2번으로 옮길 때는, 주문 상태 변경을 알림 말고도 여러 기능이 들어야 할 때다. 예를 들어 알림, 통계, 다른 화면 갱신이 같은 상태 변경을 각자 처리해야 하고, 주문이 그 기능들을 하나씩 부르기 싫어질 때다. 그때도 알림함 저장은 커밋 전에 두고, 푸시만 커밋 뒤에 두는 지금 규칙을 먼저 맞춰야 한다.

## 확인

- `OrderStatusNoticeTest`: 일곱 상태의 제목·본문이 예전 `statusMessage` 와 같다.
- `FeatureBoundaryTest`: `notification` 이 `order` 패키지에 기대지 않는다.
- 기존 통합 테스트가 접수·배정 알림의 제목·본문·FCM, 소분 방 나가기 취소 알림을 그대로 확인한다.
- 서버 테스트 전체: `./mvnw test` 103개 클래스 947개 통과(Failures 0, Errors 0, Skipped 0, Testcontainers MySQL 8.4, 2분 22초). `FeatureBoundaryTest` 4개와 `OrderStatusNoticeTest` 2개를 포함한다.

## 결론과 포기한 것

- 알림은 주문 상태 이름을 보지 않는다. 상태를 더하거나 문구를 바꿀 때는 `OrderStatusNotice` 와 그 테스트를 고친다.
- 고객이 받는 문구, 알림 종류, 받는 사람, 알림함 저장 시점, 커밋 뒤 FCM 은 그대로다.
- 이벤트 방식은 넣지 않았다. 알림을 받는 쪽이 늘면 그때 2번을 다시 보면 된다.
- `notification` 매퍼가 `orders` 테이블에서 고객 번호를 읽는 SQL 은 남겨 두었다. 화면 갱신 신호가 주문 번호만 받기 때문이다.
