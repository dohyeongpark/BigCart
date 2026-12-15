# Stamp 등급과 대행 수수료 할인 (F14)

- Jira: SCRUM-39
- 커밋: 이 문서가 들어간 `SCRUM-39 feat: Stamp 적립·등급 수수료 할인` 커밋 (브랜치 `feature/SCRUM-39-stamp-grade`)

## 배경

명세 F14 는 "받은 주문 1건마다 Stamp 1개, 등급별 수수료 할인"이다. 테이블(`users.stamp_count`, `stamp_history`)과 금액 계산기의 할인율 인자는 처음부터 있었지만, 서버는 할인율을 0 으로 고정하고 배달 완료 때 Stamp 를 쌓지 않았다(`TODO(F14)` 두 곳). 그래서 주문을 몇 번 받든 등급이 오르지 않았고 수수료도 그대로였다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 배달 완료(`door-delivered`) | 상태만 `COMPLETED` | 같은 트랜잭션에서 `stamp_history` 1행 + `stamp_count + 1` |
| 수수료 할인율 | 상수 `0` | 견적·주문 때 고객 `stamp_count` → `StampGrade` → 할인율 |
| 주문에 남는 할인율 | 항상 `0.000` | 주문 시점 등급 할인율(예: 실버 `0.100`) |
| `GET /api/members/me` | `stampCount` 만 | `grade`·`feeDiscountPercent`·`stampsToNextGrade` 추가 |
| `POST /api/orders/quote` | 금액만 | 할인에 쓴 `grade`·`feeDiscountPercent` 추가 |
| 등급 표 | 명세 문서에만 있음 | `StampGrade` enum 한 곳(웰컴 0, 실버 3, 골드 10, VIP 20 / 0·10·20·30%) |

예) 상품 71,970원, 수수료율 10% 일 때

| 등급 | 수수료 | 결제 예정 금액(배송비 3,500 포함) |
| --- | --- | --- |
| 웰컴 (Stamp 0~2) | 7,197원 | 82,667원 |
| 실버 (Stamp 3~9) | 6,477원 (6,477.3 원 미만 버림) | 81,947원 |

## 구조

```
door-delivered ─▶ ShopperOrderServiceImpl ─▶ StampService.earn(customerId, orderId)
                                               ├ INSERT stamp_history   (order_id UNIQUE: 주문당 한 번)
                                               └ UPDATE users SET stamp_count = stamp_count + 1

quote / createOrder ─▶ OrderServiceImpl.price(customerId, items)
                          ├ StampService.gradeOf(customerId) ─▶ StampGrade.of(stamp_count)
                          └ PriceCalculator.quote(items, grade.discountRate(), settings)
```

- 새 클래스: `stamp/domain/StampGrade`, `stamp/service/StampService(Impl)`, `stamp/mapper/StampMapper` + XML. 새 API 는 없다.
- 견적과 주문이 같은 `price()` 를 써서 두 금액이 어긋나지 않는다.
- 적립은 상태 전이(`markCompleted ... WHERE status = 'DELIVERING'`)가 성공한 뒤에만 실행돼 같은 주문을 두 번 적립하지 않는다. 그래도 겹치면 `order_id` UNIQUE 가 막는다.
- 누적 수는 읽고 더해 쓰지 않고 `UPDATE ... + 1` 한 줄로 올려, 같은 고객의 주문 두 건이 동시에 완료돼도 빠지지 않는다.

## 확인

- 서버 테스트 80개 통과(`./mvnw clean test`, 로컬, Testcontainers MySQL 8.4). 새로 추가: 등급 경계 단위 테스트 8개, 실버 할인 견적·주문 1개. 배달 완료 Stamp·내 정보 등급은 기존 테스트에 검사를 더했다.
- 적립 호출 삭제, 할인율 0 고정, 실버 경계 3→4 를 하나씩 일부러 넣어 보면 각각 테스트가 실패했다.
- 성능 수치: 측정 안 함(견적·주문에 `users` PK 조회 1번이 늘었다).

## 결론과 포기한 것

- 할인은 **주문 시점 등급**으로 정한다. 주문 뒤에 등급이 올라도 그 주문 수수료는 다시 계산하지 않는다(명세의 "수수료는 다시 계산하지 않는다"와 같은 규칙).
- 등급 구간·할인율은 명세의 제안값이다. 운영 중에 바꿀 값이 아니라고 보고 설정 테이블이 아닌 enum 에 뒀다. 확정 전 바뀌면 enum 한 줄만 고친다.
- 취소·환불로 Stamp 를 되돌리는 일은 없다. `COMPLETED` 이후로는 취소가 없기 때문이다.
