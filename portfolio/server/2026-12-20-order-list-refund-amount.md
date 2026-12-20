# 고객 주문 목록에 환불액 보내기

- Jira: SCRUM-84 (관련: SCRUM-52 주문 취소 표시, 국가희 2026-12-20 댓글)
- 커밋: 이 문서가 들어간 `SCRUM-84 feat: 고객 주문 목록에 환불액 보내기` 커밋 (브랜치 `feature/SCRUM-84-order-list-refund-amount`)

## 배경

앱 주문내역에서 고객이 취소한 주문이 0원으로 보였다(SCRUM-52).

- 고객이 취소하면 서버는 `refund_amount` 를 `approved_amount` 로 채운다(`OrderMapper.xml` 의 `cancelByCustomer`). 전 품목 품절로 자동 취소될 때도 같다.
- 목록의 `totalAmount` 는 승인 금액 − 환불액이다. 그래서 취소 주문은 0이다.
- 상세 `OrderDetailDto` 에는 `refundAmount` 가 있지만 목록 `OrderSummaryDto` 에는 없었다. 앱은 목록만으로 얼마를 돌려받았는지 알 수 없었다.

2026-12-20 에 박도형이 목록에도 환불액을 같이 보내기로 정했다. `totalAmount` 의 뜻은 바꾸지 않는다.

## 변경 전 / 변경 후

`GET /api/orders` 응답의 주문 한 줄이다. 승인 금액 82,667원 주문(신라면 24,990원 × 2, 아몬드 21,990원 × 1, 수수료 7,197원, 배송비 3,500원)을 예로 든다.

| 주문 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 환불 없음 | `totalAmount: 82667` | `totalAmount: 82667, refundAmount: 0` |
| 일부 품절 (신라면 2개, 49,980원 환불) | `totalAmount: 32687` | `totalAmount: 32687, refundAmount: 49980` |
| 고객 취소, 전 품목 품절 자동 취소 | `totalAmount: 0` | `totalAmount: 0, refundAmount: 82667` |
| 쇼퍼 API 응답 | - | 그대로 |

테스트로 확인한 것은 고객 취소 줄이다. 나머지 두 줄은 같은 식(승인 금액 − 환불액, 품절 환불 = 단가 × 수량)으로 적은 예다.

## 지금 앱에서 보이는 모습

앱은 서버 JSON 을 `ignoreUnknownKeys = true` 로 읽는다(`android/core/src/main/java/com/bigcart/core/di/NetworkModule.kt`). 서버를 먼저 배포해도 앱은 `refundAmount` 를 무시하고 지금처럼 취소 주문을 0원으로 보여 준다.

| 취소 주문 | 앱 수정 전 | 앱 수정 뒤 (A 후속) |
| --- | --- | --- |
| 목록 금액 | `0원` | `취소됨 · 82,667원 환불` |

배포 순서는 서버 먼저다. 앱 `OrderSummaryDto` 의 `refundAmount` 에 기본값 `= 0` 을 두면, 앱을 먼저 내보내도 예전 서버 응답을 읽을 수 있다.

## 구조

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 쿼리 | 공통 조각 `orderSelect` 가 `o.refund_amount` 를 이미 읽음 | 그대로 |
| 목록 DTO `OrderSummaryDto` | 필드 6개 | 필드 7개 (`refundAmount` 를 끝에 추가) |
| 변환 `OrderServiceImpl.getMyOrders` | `currentAmount()` 만 넘김 | `getRefundAmount()` 도 넘김 |
| 스키마 | - | 그대로 |

본문 2개 파일 수정, 테스트 1개 추가.

## 확인

- `OrderApiIntegrationTest.고객이_취소한_주문은_목록에서_결제_금액_0_환불액은_승인_금액으로_보인다`(MockMvc + Testcontainers MySQL 8.4, 로컬)를 더했다. 주문을 만들어 취소한 뒤 `GET /api/orders` 에서 그 주문의 `status`, `totalAmount`, `refundAmount` 를 본다.
  - 변경 전 코드: 실패. `status: CANCELED` 와 `totalAmount: 0` 은 맞았고, `refundAmount` 가 응답에 없었다(`Expecting actual: [] to contain exactly (and in same order): [82667]`).
  - 변경 후: 통과.
- 서버 테스트 전체 119개 통과(`./mvnw clean test`, 로컬, 1분 10초).
- 앱 화면, 배포 서버: 확인 안 함. 성능 수치: 해당 없음, 측정 안 함.

## 결론과 포기한 것

- 고객 앱은 목록 한 번으로 취소·품절 주문의 환불액을 보여 줄 수 있다. 주문마다 상세를 부르지 않아도 된다.
- 필드 이름과 뜻은 상세의 `OrderDetailDto.refundAmount` 와 같다. 앱은 값을 그대로 표시하고 계산하지 않는다.
- 원래 승인 금액 `approvedAmount` 는 목록에 넣지 않았다. 이번 결정은 환불액까지다. 목록에 원래 금액도 보여 줘야 하면 그때 필드를 더한다.
