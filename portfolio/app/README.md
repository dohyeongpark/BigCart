# App

Android 앱의 성능 개선, 구조 변경, 기술 선택 근거를 수치로 남긴다.

## 대상

- 성능: 앱 시작 시간, 화면 첫 렌더링 시간, 리컴포지션 횟수, APK 크기, 메모리
- 구조: `core`, `customer`, `shopper`, `ai` 모듈 분리 전후 빌드 시간, 가짜 Repository와 실제 Repository를 바꾸는 방식
- 기술 선택: Compose, Hilt, Room, Retrofit 등을 다른 선택지와 비교한 이유

## 기록 항목

- 변경 전과 변경 후 수치
- 측정 도구: Android Studio Profiler, Macrobenchmark, Gradle build scan 중 쓴 것
- 반복 횟수
- 환경: 기기 모델, Android 버전, debug 또는 release 빌드
- 결론: 얼마나 나아졌고 무엇을 포기했는지

## 파일 이름

`YYYY-MM-DD-주제.md` 형식으로 쓴다. 예시: `2026-12-14-cold-start.md`

## 기록 목록

기능별로 묶고, 그 안에서 날짜순으로 적는다.

### 화면과 구조

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-14 | [피그마 화면과 버튼](2026-12-14-figma-screens-and-buttons.md) | SCRUM-47, 15 | `b7c86af` `384b913` `5ad6a55` `954ddba` `09664da` |
| 12-15 | [모듈 구조](2026-12-15-android-module-structure.md) | SCRUM-42 | `e062d04` |
| 12-17 | [서버 API 연결](2026-12-17-server-api-connection.md) | SCRUM-28, 14, 15, 16, 52, 43 | `d70be2f` `3415da2` `20efd69` `8ce6b18` `3d60024` `eff9755` `c43ed3a` `91afb25` `49f276a` `e99a498` `a53fb78` |
| 12-22 | [하단 탭과 키보드 여백](2026-12-22-navigation-and-keyboard.md) | 기록 없음 | `4b9ff60` `24bf99a` `23ff710` |

### 상품 찾기, 장바구니, 주문

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-21 | [상품 찾기와 매장 고르기](2026-12-21-product-browse-and-store.md) | SCRUM-89, 90, 92, 97, 104 | `8755c57` `5070762` `a65328b` `2ab8bbb` `1fa4c32` `702d22d` `3c05fc7` `0647597` `3df937c` |
| 12-21 | [장바구니와 주문서](2026-12-21-cart-and-checkout.md) | SCRUM-88, 94, 96, 102 | `cc5304f` `2d5ae83` `65bf02a` `e83ffe8` `c9da716` `1daeeca` `ec9df8b` `8fca7ec` |
| 12-22 | [홈과 소분 구매 탭의 장바구니 아이콘](2026-12-22-cart-icon-home-group-buy.md) | 기록 없음 | `854ac39` |
| 12-22 | [주문서 테스트 2개가 실패한 원인](2026-12-22-checkout-test-failure.md) | 기록 없음 | `1daeeca`(원인) |

### 주문 알림

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-20 | [주문 알림과 자동 갱신](2026-12-20-order-push-and-refresh.md) | SCRUM-13, 95, 20 | `bb26420` `3f0a0d3` `88eb192` |

### 주문 뒤 기능과 마이 화면

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-21 | [주문 뒤 기능과 마이 화면](2026-12-21-mypage-after-order.md) | SCRUM-21, 22, 23, 64 | `2605335` `d03b498` `51768e1` `22f80f9` `07ecc84` `ea19ab7` `78c9c9b` `abd28d8` |
| 12-22 | [마이 화면 스탬프 카드](2026-12-22-mypage-stamp.md) | 기록 없음 | `e17a78d` |

### 소분 구매

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-21 | [소분 구매](2026-12-21-group-buy.md) | 기록 없음 | `5d2329f` `4019d23` `b5ca83a` `73a2cb2` `8fca7ec` `9ae6252` |
| 12-22 | [소분 구매 상품 추가 화면](2026-12-22-group-buy-product-pick.md) | 기록 없음 | `1ca70bb` |
| 12-22 | [소분 구매 버튼과 하단 탭 간격](2026-12-22-group-buy-button-gap.md) | 기록 없음 | `1ca70bb` |
| 12-22 | [소분 구매 나누는 개수](2026-12-22-group-buy-count-rule.md) | 기록 없음 | `1ca70bb` |
| 12-22 | [소분 구매 서버 연결](2026-12-22-group-buy-server-connection.md) | SCRUM-108, 109, 111 | 문서와 같은 커밋 |
| 12-22 | [소분 구매 접수 알림과 배달 과정](2026-12-22-group-buy-order-push.md) | 기록 없음 | `854ac39` |

### 쇼퍼 가입과 회원권

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-17 | [쇼퍼 회원권과 가입](2026-12-17-shopper-membership-flow.md) | SCRUM-46, 99, 52 | `b02c1d2` `6022fa8` `242f318` `e204024` `1d295ac` `732a484` `1fe6307` |
| 12-22 | [멤버십 카드 인증 버튼과 회원번호 표시](2026-12-22-membership-card-check.md) | 기록 없음 | `911cd2f` |

### 쇼퍼 피킹과 배달

| 날짜 | 문서 | Jira | 커밋 |
| --- | --- | --- | --- |
| 12-17 | [매장 도착 감지](2026-12-17-store-arrival-geofence.md) | SCRUM-43, 41, 87 | `ce5543f` `ee3d49a` `bb0381c` `a5b54db` `e8cf2d1` `c0abc18` |
| 12-21 | [쇼퍼 탭과 품목 보기](2026-12-21-shopper-tabs-and-items.md) | SCRUM-47, 83 | `486dbf0` `1963a39` `ac13807` `2c97375` |
| 12-22 | [쇼퍼 소분 배달](2026-12-22-shopper-split-delivery.md) | 기록 없음 | `a4299cc` |
| 12-22 | [쇼퍼 새 배송 탭과 알림 종](2026-12-22-shopper-new-delivery-tab.md) | 기록 없음 | 커밋 전 |
| 12-22 | [배달비 정산과 완료한 배달 화면](2026-12-22-shopper-settlement.md) | SCRUM-122, 123 | 문서와 같은 커밋 |

앱을 고치면 배경, 변경 전/후, 이유, 확인, 포기한 것을 새 문서에 적고 위 목록에 한 줄을 더한다. 측정하지 않은 값은 "측정 안 함", 해 보지 않은 확인은 "확인 안 함"으로 적는다.

새 기록은 아래 순서로 넣는다.

1. 기능을 만들거나 고친 작업이 끝날 때마다 바로 기록한다.
2. 맞는 기능 표를 찾아 날짜순(오래된 것이 위)으로 한 줄을 넣는다. 맞는 기능이 없으면 `###` 제목과 표를 새로 만든다.
3. 날짜는 파일 이름의 날짜를 쓴다. 기존 문서를 고쳤으면 줄을 늘리지 않고 그 줄의 커밋만 더한다.
4. 여러 기능에 걸친 문서는 가장 가까운 기능 한 곳에만 넣는다.

## 전체 테스트 결과

2026-12-22, `a4299cc` 기준. `./gradlew testDebugUnitTest --continue` 를 Windows PC 에서 실행했다.

| 모듈 | 테스트 | 실패 |
| --- | --- | --- |
| app | 2 | 0 |
| core | 32 | 0 |
| customer | 255 | 2 |
| shopper | 174 | 0 |
| ai | 151 | 0 |
| 합계 | 614 | 2 |

실패한 2개는 `CheckoutViewModelTest` 에 있다. 원인은 [주문서 테스트 2개가 실패한 원인](2026-12-22-checkout-test-failure.md)에 적었다.
