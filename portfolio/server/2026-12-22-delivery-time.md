# 희망 배송 시간을 시간 값으로 받기

- Jira: Jira 이슈 없음(만들지 않음)
- 커밋: `25e79e0`(서버 코드와 테스트), `9308a01`(마이그레이션 SQL)
- 요청: 국가희(앱). 코드와 SQL 은 요청 문서의 diff 를 그대로 적용했다.

## 배경

일반 주문의 배송 시간은 정해진 시간대 3개(`14-16`, `16-18`, `18-20`) 중 하나였다. 앱 주문서가 시간대 대신 시각을 고르는 팝업으로 바뀌어, 서버도 고객이 고른 시각(`14:00`)을 그대로 받아 저장해야 한다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| `POST /api/orders` 요청 | `"slotId": "14-16"` | `"deliveryTime": "14:00"` |
| 주문 응답(고객·쇼퍼의 목록과 상세) | `slotId` | `deliveryTime`(`"HH:mm"` 또는 null) |
| `GET /api/delivery-slots` 응답 | `[{date, slots: [{id, startTime, endTime, closed}]}]` | `[{date, times: ["11:00", …]}]`. 고를 수 있는 시간만 준다 |
| 고를 수 있는 시간 | 2시간짜리 시간대 3개(14시, 16시, 18시 시작) | 11:00~20:00 정각 10개 |
| 마감 기준 | 시작 3시간 전 | 같다. 3시간이 안 남은 시간은 받지 않는다 |
| DB `orders` | `delivery_slot VARCHAR(10)`, CHECK 로 세 값만 | `delivery_time TIME`. 정각과 범위는 서버가 검사 |
| 오류 코드 | `INVALID_INPUT`, `DELIVERY_SLOT_CLOSED` | 이름은 같고 문구만 바꿨다 |

소분 주문은 전과 같이 배송일만 있고 시간은 NULL 이다. API 경로도 바꾸지 않았다.

## 구조

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 날짜·시간 규칙이 있는 곳 | `DeliverySchedule`, `DeliverySlot`(enum), `DeliveryWindow`(record) | `DeliverySchedule` 하나 |
| 응답 DTO | `DeliveryDateDto`, `DeliverySlotDto` | `DeliveryDateDto` |
| 서버 안에서 넘기는 값 | `String` id 와 `DeliverySlot` | `LocalTime` |
| 시간 값 검사 | DB CHECK(`IN ('14-16', …)`)와 enum 두 곳 | 서버(`DeliverySchedule.isDeliveryTime`) 한 곳 |

파일 30개가 바뀌었다(226줄 추가, 203줄 삭제). 클래스 3개를 지웠고 마이그레이션 SQL 2개를 더했다.

## 확인

모두 로컬 Mac 에서 했다.

- 바뀐 테스트 클래스 4개(`DeliveryScheduleTest`, `OrderDeliveryApiIntegrationTest`, `ShopperSplitRoomApiIntegrationTest`, `SplitRoomApiIntegrationTest`)의 85개가 통과했다(`./mvnw test -Dtest=…`, Testcontainers). 전체 테스트는 이번에 돌리지 않았다. 요청 문서에는 전체 278개 통과로 적혀 있다(가희 PC, MySQL 8.0).
- 마이그레이션 SQL 을 MySQL 8.4.13 컨테이너에서 순서대로 실행했다. 데이터는 `78fce4e` 의 스키마와 시드(주문 3건)다.
  - 주문 3건에 옛 시간대를 넣고 첫 번째 SQL 을 실행하니 `14-16` 은 14:00, `16-18` 은 16:00, `18-20` 은 18:00 이 됐다. `updated_at` 은 그대로였다.
  - 첫 번째 SQL 뒤에는 옛 서버 방식(시간대만)과 새 서버 방식(시간만)의 INSERT 가 둘 다 들어갔다. 날짜만 있는 주문과 시간만 있는 주문은 `ck_orders_delivery` 가 막았다.
  - 두 번째 SQL 은 그사이 시간대만 들어온 주문에도 시간을 채우고 옛 컬럼을 지웠다. 끝난 뒤 `SHOW CREATE TABLE orders` 가 새 `01_schema.sql` 로 만든 표와 같았다.
  - 각 SQL 을 한 번 더 실행하면 `Duplicate column name 'delivery_time'`, `Unknown column 'delivery_slot'` 오류로 멈췄다.
- 배포 서버, 운영 DB, 앱 화면: 확인 안 함. 응답 시간: 측정 안 함.

## 배포 순서

1. VM 에서 `server/db-migration/2026-12-22_delivery_time.sql` 을 실행한다. 새 서버는 주문을 읽을 때부터 `delivery_time` 을 쓰므로 먼저 배포하면 주문 조회와 저장이 실패한다. 옛 컬럼이 남아 있어 지금 서버는 그대로 돈다.
2. 새 서버를 배포하고 Swagger 와 `GET /api/delivery-slots` 로 확인한다.
3. 가희가 새 앱을 올린다.
4. `2026-12-22_delivery_time_cleanup.sql` 을 실행한다. 이 뒤에는 옛 서버로 되돌릴 수 없다.

## 결론과 포기한 것

- 고객이 11시부터 20시까지 1시간 단위로 배송 시간을 고를 수 있다. 전에는 14시 이후 시간대 3개뿐이었다.
- 규칙이 `DeliverySchedule` 한 클래스에 모였다. 대신 DB 는 시간이 정각인지, 범위 안인지 더는 막지 않는다.
- 응답에서 "몇 시까지"(`endTime`)와 마감 표시(`closed`)가 없어졌다. 기존 주문은 시간대의 시작 시각만 남는다.
- 새 서버를 배포한 뒤 새 앱을 설치하기 전까지, 옛 앱에서 배송 시간을 골라 주문하면 400 `INVALID_INPUT` 이 난다. 두 버전을 함께 받는 기간은 두지 않았다.
