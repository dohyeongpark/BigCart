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

## 쇼퍼 회원권 제출 → 관리자 승인 (16~21) — 로컬 서버 기준

2026-12-17 사용자 결정: 앱이 ML Kit 로 먼저 확인한(뒷면·이름 일치) 회원권 사진을 서버에 올리고, 쇼퍼 활동은 관리자 웹에서 승인(APPROVED)된 뒤에만 열린다. 결과만 보내던 `POST /api/shoppers/membership/verify` 는 카드 없이 API 호출만으로 승인될 수 있어 없앴다. 같은 날 추가 결정으로 ML Kit 추출 글자(ocrText)는 서버로 보내지 않는다(기기 안 확인에만 쓴다).
로컬 서버(04~15 와 같은 방식), 테스트 쇼퍼 `localshopper@example.com`(이름 김쇼퍼, 로컬 가입 API 로 만듦), 로컬 관리자 `admin@bigcart.test`(시드 계정)로 확인했다.

| 파일 | 화면 | 확인한 것 |
|---|---|---|
| `16_shopper_not_submitted.png` | 쇼퍼 로그인 직후 | 서버 status 가 null → "회원권 인증이 필요해요" + 회원권 인증하기 |
| `17_membership_camera.png` | 회원권 촬영(카메라만) | 안내 문구를 "관리자가 사진을 확인해 승인해요"로 바꿈 |
| `18_membership_rejected_no_upload.png` | 글자 없는 사진 | 앱 사전 확인에서 거절, 서버에 아무것도 올라가지 않음(status 계속 null) |
| `19_shopper_pending.png` | 제출 뒤 | 서버 status PENDING → "관리자가 확인하고 있어요" + 새로고침 |
| `20_admin_pending.jpg` | 로컬 관리자 웹 `/admin/memberships` | 제출한 사진이 승인 대기 목록에 보임 → 승인 |
| `21_shopper_home_after_approval.png` | 앱 다시 열기 | 서버 status APPROVED → 쇼퍼 홈(오늘 주문) 진입. 승인 전 `GET /api/shopper/orders/available` 는 403 MEMBERSHIP_NOT_APPROVED, 승인 뒤 200 |

확인하지 못한 것: 실제 카드 뒷면을 S23 카메라로 찍는 단계. 원격이라 카메라 앞에 카드를 둘 수 없어서, 앱이 보내는 것과 같은 multipart 를 curl 로 대신 올렸고(이때는 `ocrText` 파트도 있었으나 지금 앱은 `image` 하나만 보낸다) 사진은 개인정보가 없는 대체 이미지(17번 스크린샷)를 썼다. 사진을 올리는 앱 코드는 `MembershipSubmitTest` 로 확인했다.

### 서버(B)에 전할 것 (회원권)

- 앞서 요청한 `ocrText` 파트·`ocr_text` 컬럼은 취소한다. 2026-12-17 사용자 결정으로 앱이 추출 글자를 보내지 않고 `image` 파트만 보낸다(서버 변경 필요 없음).
- 앞에 적은 `/verify` 요청은 취소한다(앱이 더 이상 쓰지 않는다). 승인 1년 만료(EXPIRED·validUntil)는 B 의 SCRUM-37 로 들어왔고 앱이 아래 22~26 처럼 반영했다.
- 시드 쇼퍼 `shopper2@bigcart.test` 의 회원권 사진(`/uploads/membership/demo-shopper2.jpg`)이 404 다.

## 회원권 만료·재진입 반영 (22~26) — 로컬 서버(B 의 SCRUM-37 반영본) 기준

B 가 회원권 승인 1년 만료(EXPIRED, `validUntil`)와 심사 뒤 사진 삭제를 서버에 넣었다(7db5858). 앱을 거기에 맞췄다.

- 쇼퍼는 로그인 응답·자동 로그인에 저장된 `approved` 를 믿지 않고, 앱을 열 때마다 인증 화면이 `GET /api/shoppers/membership` 으로 지금 상태를 확인해 APPROVED 일 때만 쇼퍼 홈으로 보낸다. 관리자가 승인하면 다시 로그인하지 않아도 반영되고, 만료되면 바로 막힌다.
- EXPIRED 는 "인증이 만료됐어요" + 만료일 + 다시 제출하기. 앱이 모르는 상태 값은 심사 중·승인으로 짐작하지 않고 "인증 상태를 확인할 수 없어요" + 새로고침.
- 문구: "심사가 끝나면 사진을 삭제해요". 10MB 를 넘는 사진은 올리지 않고 다시 찍게 한다(카메라 사진은 긴 변 1600px JPEG 라 보통 1MB 안팎).

| 파일 | 화면 | 확인한 것 |
|---|---|---|
| `22_membership_notice_photo_deleted.png` | 회원권 촬영 | 안내 "이름이 맞는 사진만 올라가요. 심사가 끝나면 사진을 삭제해요." |
| `23_pending_after_submit.png` | 제출 뒤 | `validUntil` null, status PENDING → 심사 중(유효기간 표시 없음) |
| `24_admin_pending_photo_delete_notice.jpg` | 로컬 관리자 웹 | 제출 사진이 목록에 보임, "승인하거나 반려하면 회원권 사진은 바로 삭제돼요" → 승인 |
| `25_relaunch_shopper_home.png` | 앱 다시 열기(다시 로그인 안 함) | 로그인 때 받은 `approved` 는 false 였지만 상태 조회가 APPROVED → 쇼퍼 홈 |
| `26_shopper_expired.png` | 승인 1년 지난 쇼퍼 | status EXPIRED, validUntil 2025-12-10 → "인증이 만료됐어요" + 다시 제출하기. 서버도 주문 API 를 403 MEMBERSHIP_NOT_APPROVED 로 막음 |

만료 화면은 로컬 복사본의 시드 쇼퍼 `shopper1@bigcart.test` 승인일을 2024-12-10 으로 바꿔 만들었다(저장소 시드는 그대로).
로컬 H2 는 MySQL 의 `DATE(...) + INTERVAL 1 YEAR` 를 읽지 못해 복사본에서만 `DATEADD(YEAR, 1, ...)` 로 바꿔 돌렸다. 배포 서버(MySQL)에는 해당 없다.

## 상품 사진 (27~30) — 로컬 서버 기준

2026-12-17 사용자 결정: 상품 사진은 서버가 주는 `imageUrl`(코스트코 쇼핑몰 이미지 주소, https)로 앱에서 띄운다. 이미지 로더는 Coil 3.3.0.

- 사진이 있으면 사진(흰 배경, 잘리지 않게 Fit), 불러오는 중·실패·주소 없음이면 기존 카테고리 아이콘 그림.
- 미리보기·스냅샷(Paparazzi)은 네트워크 없이 아이콘 그림 그대로.
- 이미지 요청에는 앱 API 클라이언트(JWT 를 붙임)를 쓰지 않고 Coil 기본 OkHttp 로 보낸다(토큰이 외부 쇼핑몰로 가지 않게).
- 장바구니(Room `cart_item`)에 `imageUrl` 칸을 추가했다(DB 버전 2, 기존 장바구니는 지우지 않고 칸만 추가).
- 주소 확인: `https://www.costco.co.kr/medias/...jpg` 가 앱과 같은 요청(okhttp)으로 200 image/jpeg. 핫링크 차단 없음.

| 파일 | 화면 | 확인한 것 |
|---|---|---|
| `27_home_product_photos.png` | 홈 "지금 많이 담는 상품" | 그리드 카드에 상품 사진 |
| `28_product_detail_photo.png` | 상품 상세 | 상단 이미지 영역에 사진 |
| `29_category_list_photos.png` | 카테고리(정육·수산) | 목록 카드에 사진 |
| `30_cart_photo.png` | 장바구니 | 상세에서 담은 상품이 사진과 함께 보임 |

사진이 아직 아이콘인 곳(서버 응답에 사진 주소가 없음): 주문 상세 품목(`OrderItemDto`), 쇼퍼 장보기 품목(`ShopperOrderItemDto`), AI 장보기 후보(`GET /api/catalog` 항목). 서버(B)가 이 응답에 `imageUrl` 을 넣어 주면 앱은 같은 썸네일 컴포넌트에 넘기기만 하면 된다.

2026-12-18: 앱 `OrderItemDto`·`ShopperOrderItemDto`·`CatalogItemDto` 에 `imageUrl`(없으면 null)을 추가하고 주문 상세·쇼퍼 품목 화면이 사진 썸네일을 쓰게 연결했다. 서버 쪽은 2026-12-18 master 에 합쳐졌고, 12-20 배포 서버 `GET /api/catalog` 응답에 `imageUrl` 이 오는 것을 확인했다. AI 장보기 후보는 Room `catalog_cache` 에 칸이 없어 아직 아이콘이다.

## 주문 취소 · 로그아웃 (31~37) — 로컬 서버 기준, 2026-12-18

04~15 와 같은 방식(서버 master `c43ed3a` 의 복사본, H2, `adb reverse tcp:8080`, Galaxy S23). 로컬 고객 계정과 쇼퍼 계정(회원권 미제출)으로 확인했다. 배송 주소는 기기에서 한글을 칠 수 없어 영문 `Daegu Station` 으로 넣었다(Geocoder 로 좌표 변환, 대구점 20km 이내).

| 파일 | 화면 | 확인한 API | 결과 |
|---|---|---|---|
| `31_order_placed_item_icon.png` | 주문 상세(주문 #4, 접수) | `POST /api/orders`, `GET /api/orders/{id}` | 서버가 품목 사진 주소를 주지 않아(null) 품목은 기존 아이콘으로 정상 표시 |
| `32_order_cancel_confirm.png` | 주문 취소 확인 시트(주문 #5) | 없음(확인 전에는 보내지 않음) | "주문을 취소할까요?" + 주문 취소 / 계속 주문하기 |
| `33_order_canceled.png` | 취소 뒤 주문 상세 | `POST /api/orders/{id}/cancel` | "주문이 취소됐어요", 스테퍼 숨김, 품목에 "대기" 배지 없음, 하단 "주문내역 보기" |
| `34_order_list_canceled.png` | 주문내역 | `GET /api/orders` | 주문 #4·#5 "취소됨", 금액은 서버 값(0원) |
| `35_customer_logout_relaunch_login.png` | 고객 로그아웃 → 앱 강제 종료 후 다시 실행 | `POST /api/auth/logout` → 204 | 로그인 화면. 자동 로그인으로 넘어가지 않음 |
| `36_shopper_pending_before_logout.png` | 쇼퍼 로그인 직후(인증 대기) | `GET /api/shoppers/membership` | "회원권 인증이 필요해요" + 로그아웃 버튼 |
| `37_shopper_logout_login.png` | 쇼퍼 로그아웃 뒤 | `POST /api/auth/logout` → 204 | 로그인 화면. 서버 로그에 쇼퍼 로그아웃 호출이 남음(서버가 FCM 토큰을 지움) |

### 테스트 중 고친 앱 버그

- **쇼퍼 로그아웃이 서버를 부르지 않음**: 토큰만 지워서 서버에 FCM 토큰이 남아, 로그아웃한 폰으로 주문 푸시가 계속 갈 수 있었다. 쇼퍼 홈·인증 대기 화면의 로그아웃도 `POST /api/auth/logout` 을 부른다(37번에서 204 확인).
- **주문 취소 버튼이 한 번에 바로 취소**: 되돌릴 수 없는데 확인 없이 취소됐다. 확인 시트(32번)를 거친다.
- **고객이 취소한 주문이 "품목별 진행 현황 · 1개 중 0개 담음"과 "대기" 배지로 보임**: 더 진행되지 않는 주문인데 진행 중처럼 보였다. 제목을 "주문한 상품"으로, 대기 품목은 배지 없이 보인다(33번). `ItemBadgeTest` 3개.

### 확인하지 못한 것

- 알림 삭제: 서버에 알림 삭제 API 가 없고(`GET /api/notifications` 만 있음) 앱에도 삭제 버튼이 없다. 서버(B) 작업이 먼저 필요하다.
- 승인된 쇼퍼의 쇼퍼 홈에서 로그아웃: 같은 `logout` 함수를 쓰므로 인증 대기 화면(36~37)으로 대신 확인했다.
