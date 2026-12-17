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

## 아직 확인하지 못한 것

- **로그인이 필요한 화면 전부**(홈·매장 선택, 상품 목록·상세, 장바구니·주문서 금액, 주문 생성·상세, 마이페이지 닉네임, 알림함, 쇼퍼 화면).
  실서버에 테스트 계정 `bigcart@gmail.com` 이 없고(`email-check` 결과 `available=true`), 실서버 계정 만들기·로그인은 사용자 확인이 필요해 보류했다. 로그인 뒤 이어서 찍는다.
- 비로그인 상태의 공개 API 는 curl 로 응답을 확인했다: `GET /api/stores`(2개 매장), `GET /api/products`(391개), `GET /api/products/1`, `GET /api/catalog`(version 7).

## 서버(B)에 전할 것

- 쇼퍼 회원권: 앱은 사진 없이 결과만 보내는 `POST /api/shoppers/membership/verify` 를 쓰는데 서버에는 사진 multipart `POST /api/shoppers/membership` 만 있다. `MembershipStatusDto.validUntil` 도 없다.
- `ErrorCode.java` 의 "앱 ApiErrorCode 에 추가 요청" TODO(NICKNAME_DUPLICATED·NICKNAME_NOT_ALLOWED·REVIEW_ALREADY_WRITTEN 등)는 앱에 반영됐다.
- 한글 닉네임을 퍼센트 인코딩 없이 보내면 Tomcat 이 HTML 400 을 준다(앱 Retrofit 은 인코딩하므로 문제없음, curl 테스트 시 주의).
