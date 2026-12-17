# 2026-12-17 실서버 연동 화면 확인

- 서버: B 배포 서버 `https://34-47-114-151.sslip.io/` (Swagger `/swagger-ui/index.html`)
- 기기: Galaxy S23 (실기기, USB), debug APK
- 앱 설정: `RepositoryModule`·`ShopperRepositoryModule` 를 `Remote*Repository` 로 교체, `core/build.gradle.kts` 의 서버 주소 기본값을 배포 서버로 변경

## 스크린샷

| 파일 | 화면 | 확인한 API | 결과 |
|---|---|---|---|
| `01_login.png` | 로그인(고객 탭) | - | 화면 표시. 가짜 저장소 안내 문구는 지움 |
| `02_signup_nickname_length.png` | 회원가입 · 닉네임 1자 | 없음(앱이 먼저 2~20자 검사) | "닉네임은 2~20자로 입력해 주세요." |
| `03_signup_nickname_ok.png` | 회원가입 · 이메일·닉네임 확인 | `GET /api/auth/email-check`, `GET /api/auth/nickname-check` | 실서버 응답 `available=true` → "사용할 수 있는 이메일/닉네임이에요." |

## Swagger 와 앱 Retrofit 대조 (2026-12-17)

경로·필드가 모두 맞는다: auth(가입·이메일/닉네임 확인·로그인·로그아웃·아이디/비밀번호 찾기), stores, products(목록·상세), orders(quote·생성·목록·상세·취소), members/me(내 정보·닉네임·FCM), notifications, catalog, shopper/orders(목록·수락·도착·담음·품절·영수증·결제·출발·문 앞 배송).

## 로그인 뒤 화면 (04~15) — 로컬 서버 기준

01~03 과 달리 **로컬 서버(server/ 같은 커밋 `ac40a69`, H2 MySQL 모드, localhost)** 에서 찍었다. 배포 서버에 테스트 계정을 만들지 않으려고 `server/` 를 저장소 밖에 복사해 띄웠고(`server/` 코드는 고치지 않음), 시드 데이터(매장 2개·상품 391개)는 배포 서버와 같다. 기기는 `adb reverse tcp:8080` 으로 연결했다.

| 파일 | 화면 | 확인한 API | 결과 |
|---|---|---|---|
| `04_signup_local.png` | 회원가입(이메일·닉네임 확인 통과) | `email-check`, `nickname-check`, `POST /api/auth/signup` | 가입·로그인 성공 |
| `05_home.png` | 고객 홈 | `GET /api/stores`, `GET /api/products` | 서버 상품을 누적 주문 수 순으로 표시 |
| `06_store_select.png` | 매장 선택 | `GET /api/stores` | 대구점·대구혁신도시점 |
| `07_product_list.png` | 카테고리(정육·수산) | `GET /api/products?category=` | 서버 목록 표시 |
| `08_product_detail.png` | 상품 상세 | `GET /api/products/{id}` | 이름·가격·단위가격 표시 |
| `09_cart.png` | 장바구니 | `POST /api/orders/quote` | 상품 금액 19,990원 |
| `10_checkout_quote.png` | 주문서 | `POST /api/orders/quote` | 수수료 1,999원 · 배송비 3,500원 · 결제 예정 25,489원(서버 값) |
| `11_order_detail.png` | 주문 상세(주문 #4) | `POST /api/orders`, `GET /api/orders/{id}` | 접수(1/6), 품목 대기, 취소 버튼 표시 |
| `12_order_list.png` | 주문내역 | `GET /api/orders` | 주문 접수 · 25,489원 |
| `13_mypage.png` | 마이 | `GET /api/members/me` | 닉네임 `bigcarttester님` 표시 |
| `14_notifications.png` | 알림함 | `GET /api/notifications` | 빈 목록 화면 |
| `15_home_bell_after_fix.png` | 홈(수정 뒤) | `GET /api/notifications` | 안 읽은 알림이 없어 종 빨간 점 꺼짐 |

### 테스트 중 고친 앱 버그

- **주문이 400 으로 실패**: 주문서가 배송지 좌표 없이 `POST /api/orders` 를 보내 서버가 `INVALID_INPUT`("입력한 값을 다시 확인해 주세요.")을 돌려줬다. 결제 버튼에서 기기 Geocoder 로 주소 → 좌표를 구해 견적(서버 20km 판정)과 주문에 넣는다. 주소를 못 찾으면 주문하지 않고 안내한다. `CheckoutViewModelTest` 4개.
- **알림이 없는데 종에 빨간 점**: 홈 상단 바가 `hasUnread = true` 로 고정돼 있었다. 서버 알림의 `read` 값으로 계산하고 화면 재진입 때 다시 확인한다. `HomeUnreadDotTest` 4개.

### 남은 것

- 상품 사진: 서버 `imageUrl` 은 오는데 앱에 이미지 로더가 없어 카테고리 아이콘으로 표시한다. 서버 이미지가 외부 쇼핑몰 주소(`costco.co.kr`)라 그대로 쓸지 B 와 정해야 한다.
- 주소 → 좌표는 기기 Geocoder(네트워크 필요)에 기댄다. 주소 검색 화면은 아직 없다(TODO).
- 배포 서버에서의 로그인 뒤 화면, 쇼퍼 화면(승인된 쇼퍼 계정 필요)은 아직 찍지 않았다.

## 배포 서버에서 아직 확인하지 못한 것

- **로그인이 필요한 화면**(위 04~15 는 로컬 서버로 확인함, 쇼퍼 화면은 미확인).
  실서버에 테스트 계정 `bigcart@gmail.com` 이 없고(`email-check` 결과 `available=true`), 배포 서버에 테스트 계정을 만들지 않았다.
- 비로그인 상태의 공개 API 는 curl 로 응답을 확인했다: `GET /api/stores`(2개 매장), `GET /api/products`(391개), `GET /api/products/1`, `GET /api/catalog`(version 7).

## 서버(B)에 전할 것

- 쇼퍼 회원권: 앱은 사진 없이 결과만 보내는 `POST /api/shoppers/membership/verify` 를 쓰는데 서버에는 사진 multipart `POST /api/shoppers/membership` 만 있다. `MembershipStatusDto.validUntil` 도 없다.
- `ErrorCode.java` 의 "앱 ApiErrorCode 에 추가 요청" TODO(NICKNAME_DUPLICATED·NICKNAME_NOT_ALLOWED·REVIEW_ALREADY_WRITTEN 등)는 앱에 반영됐다.
- 한글 닉네임을 퍼센트 인코딩 없이 보내면 Tomcat 이 HTML 400 을 준다(앱 Retrofit 은 인코딩하므로 문제없음, curl 테스트 시 주의).
- 상품 `imageUrl` 이 외부 쇼핑몰(`costco.co.kr`) 이미지 주소다. 앱에서 그대로 불러와도 되는지(저작권·핫링크) 정해 주면 이미지 로더를 붙인다.
- `POST /api/orders` 는 `latitude`·`longitude` 가 없으면 `INVALID_INPUT` 이다(앱이 맞춤). 명세 9장에 필수라고 적어 두면 좋겠다.
