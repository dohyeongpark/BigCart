# BigCart 서버 구조

> 기준: `master` `b4bf05c`(2026-12-19) 코드, 2026-12-19 정리. 처음에는 `feeac98` 을 읽고 정리했고, 같은 날 머지한 SCRUM-67·68 을 반영했다. 이어서 SCRUM-75·76 과 SCRUM-70·73·77·78·79(`925d49b`)에서 바뀐 동작을 반영했다. 2026-12-21 에 찜 목록(11장)을, 2026-12-22 에 장바구니(12장)와 배송지 목록(19장), 소분 구매(6.2)를 더했다.
> 배포 절차는 `docs/BigCart 서버 배포.md`, 테이블·컬럼·시드는 `docs/BigCart DB 설계.md`, API 요청·응답 필드와 오류 코드 원문은 `docs/BigCart 개발 명세서.md` 9장, 앱 구조는 `docs/code-overview.md` 를 본다.

## 목차

1. [한눈에 보기](#1-한눈에-보기)
2. [빌드와 설정](#2-빌드와-설정)
3. [아키텍처 원칙](#3-아키텍처-원칙)
4. [패키지와 계층](#4-패키지와-계층)
5. [요청 처리: 인증과 오류](#5-요청-처리-인증과-오류)
6. [주문 상태와 금액](#6-주문-상태와-금액)
7. [쇼퍼 진행 단계](#7-쇼퍼-진행-단계)
8. [알림 (알림함 + FCM)](#8-알림-알림함--fcm)
9. [A02 후기 요약](#9-a02-후기-요약)
10. [회원권 심사와 관리자 웹](#10-회원권-심사와-관리자-웹)
11. [찜 목록](#11-찜-목록)
12. [장바구니](#12-장바구니)
13. [업로드 파일](#13-업로드-파일)
14. [DB](#14-db)
15. [배포](#15-배포)
16. [API 목록](#16-api-목록)
17. [테스트](#17-테스트)
18. [남은 TODO와 알려진 문제](#18-남은-todo와-알려진-문제)
19. [배송지 목록](#19-배송지-목록)

---

## 1. 한눈에 보기

- **기술**: Java 21 · Spring Boot 4.2.0(Spring MVC, 내장 Tomcat) · MyBatis 4.1.0(XML 매퍼) · MySQL 8.4 · Thymeleaf(관리자 웹) · springdoc-openapi 3.2.1(Swagger) · nimbus-jose-jwt 10.11.1(JWT HS256) · spring-security-crypto(BCrypt 만) · google-auth-library 1.60.0(FCM HTTP v1 인증) · spring-boot-starter-mail(Gmail SMTP) · Testcontainers(MySQL).
- 명세서 2장 표에 적힌 "Java 17, Spring Boot 3, Spring Security + JWT, Firebase Admin SDK" 와 실제가 다르다. Spring Security 필터 체인 없이 `@LoginUser` 인자 해석기로 인증하고, FCM 은 Firebase Admin SDK 대신 HTTP v1 API 를 직접 부른다.
- **규모**: 앱 API 62개(로그인 필요 49개) + 관리자 웹 8개, 테이블 18개, 매퍼 XML 15개, Java 약 8,500줄, 테스트 33개 클래스 243개.
- **역할**: 서버 전체, 금액 계산, 주문 상태 전이, A02, 관리자 웹은 B(박도형). 앱은 서버가 준 금액과 상태를 표시만 한다.

```
server/
├─ src/main/java/com/bigcart/server/
│  ├─ global/                                  auth(JWT·@LoginUser), config, error(ErrorCode·전역 예외 처리)
│  ├─ auth/ member/ membership/ admin/         가입·로그인, 내 정보, 쇼퍼 회원권, 관리자 웹
│  ├─ store/ product/ catalog/ review/         매장, 상품, A01 카탈로그, 후기와 A02 요약
│  └─ order/ shopper/ stamp/ notification/ wishlist/ cart/ setting/   고객 주문, 쇼퍼 진행, Stamp, 알림, 찜 목록, 장바구니, 설정값
├─ src/main/resources/
│  ├─ mapper/            MyBatis XML (기능별 폴더)
│  ├─ db/                01_schema ~ 06_seed_product_detail (빈 DB 를 처음 만들 때만 실행)
│  ├─ templates/admin/   login.html, memberships.html
│  └─ nickname/          닉네임 금지어·허용어 목록
├─ db-migration/         운영 DB 에 손으로 적용하는 변경 SQL
├─ compose.yaml          로컬 MySQL
├─ compose.prod.yaml     운영 (MySQL + 서버 + Caddy)
└─ Dockerfile, Caddyfile
```

---

## 2. 빌드와 설정

| 파일 | 내용 |
|---|---|
| `pom.xml` | Spring Boot 4.2.0 부모, Java 21, 라이브러리 버전 |
| `src/main/resources/application.properties` | 공통 설정. 비밀 값은 모두 환경 변수로 받는다 |
| `src/main/resources/application-local.properties` | `local` 프로필: `server/.env` 를 읽어 로컬 MySQL 에 접속, 개발용 헤더 인증을 켠다 |
| `src/test/resources/config/application.properties` | 테스트에서 AI API·FCM·메일 키를 비워 외부 호출을 막는다 |
| `compose.yaml` / `compose.prod.yaml` | 로컬 MySQL / 운영 전체 구성 |
| `Dockerfile` | 2단계 빌드(Maven → temurin 21 JRE). 이미지 빌드에서는 테스트를 건너뛴다 |
| `deploy.sh` | VM 에서 운영 구성을 다시 띄우고 응답을 확인한다. 자동 배포가 SSH 로 실행한다 |
| `../.github/workflows/server.yml` | master 에 `server/` 변경이 올라오면 테스트 후 VM 에 자동 배포(GitHub Actions) |

로컬 실행: `cd server && docker compose up -d` 로 MySQL 을 띄우고 `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` (IntelliJ 는 활성 프로필 `local`). 시연 계정은 `docs/BigCart DB 설계.md` 1장.

| 설정 키 | 기본값 | 내용 |
|---|---|---|
| `bigcart.jwt.secret` | 환경 변수 `BIGCART_JWT_SECRET` | 32바이트 이상. 비면 실행할 때마다 임의 키를 만든다(로컬·테스트) |
| `bigcart.jwt.expiration` | `P7D` | 토큰 유효 기간 7일. 재발급 API 는 없다 |
| `bigcart.auth.dev-header-enabled` | `false` (`local` 프로필과 통합 테스트는 `true`) | 토큰 없이 `X-User-Id`·`X-User-Role` 헤더로 로그인 사용자를 정한다. 운영에서는 끈다 |
| `bigcart.upload-dir` | `uploads` (운영 `/app/uploads` 볼륨) | 업로드 파일 폴더 |
| `spring.servlet.multipart.max-file-size` / `max-request-size` | 10MB / 20MB | 넘으면 400 `INVALID_INPUT` |
| `bigcart.fcm.credentials-path` | 환경 변수 `BIGCART_FCM_CREDENTIALS` | Firebase 서비스 계정 키 경로. 비면 FCM 대신 로그만 남긴다 |
| `bigcart.ai.api-key` / `model` / `url` / `timeout` | `AI_API_KEY` / `AI_MODEL`(비우면 `gpt-5.4-nano`) / `AI_API_URL`(비우면 OpenAI 주소) / 10초 | 키가 비면 A02 요약을 만들지 않는다. OpenAI 호환 Chat Completions 주소면 바꿔 쓸 수 있다 |
| `spring.mail.username` / `password` | `MAIL_USERNAME` / `MAIL_PASSWORD` | Gmail SMTP. 비면 인증번호를 메일 대신 서버 로그에 남긴다 |

---

## 3. 아키텍처 원칙

코드 전체에 반복되는 규칙이다.

1. **금액과 상태는 서버만 정한다.** 견적(`POST /api/orders/quote`)과 주문(`POST /api/orders`)은 같은 계산(`OrderPlacer.price`)을 거치고, 소분 주문도 이 계산을 쓴다. 앱이 보낸 금액은 받지 않는다. 주문할 때 상품 이름·단가·수수료율·할인율·할증 여부를 주문 행에 복사해 두므로 나중에 가격이나 설정이 바뀌어도 주문 금액은 그대로다.
2. **규칙은 순수 Java 클래스에 둔다.** 상태 전이(`OrderStateMachine`), 금액(`PriceCalculator`), 환불(`RefundCalculator`), 배달 거리(`DeliveryRangeChecker`), 등급(`StampGrade`), 닉네임 검사(`Nickname`)는 Spring·DB 없이 단위 테스트한다. 서비스는 그 결과를 DB 와 알림에 반영한다.
3. **상태 변경은 두 겹으로 막는다.** 쇼퍼 동작은 주문 행을 `SELECT … FOR UPDATE OF o` 로 잠그고, 상태를 바꾸는 UPDATE 에는 `WHERE status = 이전 상태` 조건을 붙인다. 바뀐 행이 0이면 `INVALID_STATUS`(수락 경쟁이면 `ORDER_ALREADY_ASSIGNED`)로 거부한다. 소분 주문이면 주문보다 방 행을 먼저 잠근다(6.2).
4. **상태가 바뀔 때마다 `order_status_history` 에 한 줄을 남긴다.**
5. **알림은 커밋 뒤에만 보낸다.** 알림함 행은 같은 트랜잭션에 쓰고, FCM 은 커밋이 끝난 뒤 별도 스레드에서 보낸다. 롤백되면 FCM 도 나가지 않는다.
6. **오류 응답은 한 가지 모양이다.** 서비스는 `BusinessException(ErrorCode)` 만 던지고 응답은 항상 `{"code": …, "message": …}` 다. 코드 이름은 앱 `ApiErrorCode`(`android/core` 의 `network/ApiResult.kt`)와 1:1 로 맞춘다.
7. **SQL 은 매퍼 XML 에만 둔다.** 스키마는 `db/01_schema.sql` 이 기준이고, 운영 DB 변경은 `db-migration/` 스크립트로 한다. ORM 자동 생성은 쓰지 않는다.
8. **외부 키가 없어도 돈다.** FCM(`FcmSender`)과 인증번호 메일(`VerificationCodeSender`)은 실제 구현과 로그만 남기는 구현이 있고, 설정값이 비면 로그 쪽이 뜬다. GMS 키가 비면 요약 카드만 빠진다. 로컬과 테스트는 외부 키 없이 돈다.

---

## 4. 패키지와 계층

- 계층: `controller → service(인터페이스 + Impl) → mapper(인터페이스 + XML)`. 다른 기능이 필요하면 그 기능의 서비스 인터페이스를 부른다(예: `NotificationService`, `StampService`, `MembershipService`).
- 이름: 요청·응답·DB 행 모두 `…Dto`(DB 행은 `…RowDto`), 서비스 구현은 `…ServiceImpl`. 순수 규칙은 각 기능의 `domain/`.

| 패키지 | 주요 클래스 | 하는 일 |
|---|---|---|
| `global/auth` | `JwtProvider`, `LoginUserArgumentResolver`, `AuthUser`, `Role` | JWT 발급·검증, `@LoginUser` 로 로그인 사용자 주입, 역할 검사 |
| `global/config` | `WebMvcConfig`, `PasswordConfig`, `OpenApiConfig`, `ClockConfig` | 인자 해석기 등록, 공개 업로드(`/uploads/door`, `/uploads/profile`) 제공, BCrypt, Swagger, 배송 마감을 판단하는 시계(한국 시각) |
| `global/error` | `ErrorCode`(28개), `BusinessException`, `GlobalExceptionHandler` | 오류 코드와 응답 변환 |
| `auth` | `AuthServiceImpl`, `PasswordResetStore`, `MailVerificationCodeSender` | 가입, 중복 확인, 로그인·로그아웃, 이메일 찾기, 비밀번호 재설정(인증번호 3분·이메일당 10분에 3번·틀림 5번까지, 재설정 토큰 10분, 서버 메모리에 보관). 비밀번호는 UTF-8 72바이트 이하 |
| `member` | `MemberServiceImpl`, `ProfileImageStorage`, `domain/Nickname`, `domain/Profanity`, `domain/NameMasker` | 내 정보(Stamp·등급 포함), 닉네임 변경, 프로필 사진 올리기·바꾸기·지우기, FCM 토큰 등록, 남에게 보이는 이름(닉네임, 없으면 가린 실명) |
| `membership` | `MembershipServiceImpl` | 쇼퍼 회원권 사진 제출·상태 조회, 승인·반려 |
| `admin` | `AdminController`, `AdminSessionInterceptor` | 관리자 웹(로그인, 회원권 목록·사진·승인·반려) |
| `store` | `StoreServiceImpl` | 매장 목록 |
| `product` | `ProductServiceImpl` | 상품 목록(상위 탭·검색어·페이지, 누적 주문 수 순)과 상세(설명·고시·후기·AI 요약 포함). 푸드코트는 뺀다 |
| `catalog` | `CatalogServiceImpl` | A01 용 전체 카탈로그 스냅샷. 앱 버전이 최신이면 304. 매일 04:00 인기도가 바뀌었으면 버전을 올린다 |
| `review` | `ReviewServiceImpl`, `ReviewSummaryGenerator`, `ChatCompletionsReviewSummaryClient` | 후기 쓰기·고치기·지우기, A02 요약 |
| `order` | `OrderServiceImpl`, `OrderPlacer`, `domain` 아래 규칙 클래스 | 고객 견적·주문·목록·상세·취소, 배송 시간, 상태 전이·금액·환불·배달 거리 규칙. `OrderPlacer` 는 일반 주문과 소분 주문이 같이 쓰는 금액 계산과 주문 저장이다. `domain/DeliveryProgress` 는 배송 중인 쇼퍼가 매장에서 내 문 앞까지 몇 % 왔는지 계산한다 |
| `splitroom` | `SplitRoomServiceImpl`, `SplitRoomAutoCancelScheduler`, `domain` 아래 규칙 클래스 | 소분 방 만들기·목록·상세·삭제, 참여·수량 수정·나가기, 1분마다 자동 취소 |
| `shopper` | `ShopperOrderServiceImpl`, `ShopperLocationServiceImpl` | 쇼퍼 주문 목록, 수락부터 문 앞 배달 완료까지. 고객 이름은 실명 대신 닉네임, 없으면 가린 실명. 배송 중인 쇼퍼가 보낸 마지막 위치를 서버 메모리에 보관 |
| `stamp` | `StampServiceImpl`, `domain/StampGrade` | 수령 완료 때 Stamp 1개 적립, 등급과 할인율 |
| `notification` | `NotificationServiceImpl`, `fcm/HttpV1FcmSender` | 알림함 저장, 커밋 뒤 FCM 발송 |
| `wishlist` | `WishlistServiceImpl` | 고객의 찜하기·찜 풀기·내 찜 목록. 없는 상품과 푸드코트 메뉴는 찜할 수 없다 |
| `cart` | `CartServiceImpl` | 고객별 장바구니 조회·수량 정하기·빼기 |
| `address` | `AddressServiceImpl` | 고객별 배송지 목록(최대 10개)과 기본 배송지. 앱 주문서의 "배송지 변경"이 쓴다(수정 API 는 아직 안 씀) |
| `setting` | `AppSettingMapper`, `SettingKey` | `app_setting` 키-값(수수료율, 배송비, 할증, 카탈로그 버전) |

---

## 5. 요청 처리: 인증과 오류

```mermaid
flowchart LR
    App[앱] -->|HTTPS| Caddy
    Caddy -->|HTTP 8080| MVC[Spring MVC]
    MVC --> R["LoginUserArgumentResolver<br/>(@LoginUser 가 있는 API)"]
    R --> C["Controller<br/>@Valid 요청 검사"]
    C --> S["Service @Transactional<br/>역할 검사 · 규칙 · 상태 전이"]
    S --> M[Mapper XML]
    M --> DB[(MySQL)]
    S -.->|커밋 뒤| F[FCM 발송 스레드]
    S -.->|BusinessException| H[GlobalExceptionHandler]
    H -.->|"code · message JSON"| App
```

### 5.1 인증

- `@LoginUser AuthUser user` 파라미터가 있는 API 만 로그인이 필요하다(31개). 매장·상품·카탈로그·후기 목록과 로그인 전 인증 API 는 열려 있다.
- `LoginUserArgumentResolver` 순서
  1. `Authorization: Bearer {JWT}` 가 있으면 서명과 만료를 검사하고 `sub`(사용자 id)와 `role` 을 꺼낸다.
  2. 토큰이 없고 `bigcart.auth.dev-header-enabled=true` 면 `X-User-Id`·`X-User-Role` 헤더를 읽는다.
  3. 둘 다 아니면 401 `UNAUTHORIZED`.
- 역할은 서비스가 `user.requireRole(Role.CUSTOMER)` 처럼 직접 검사한다(다르면 403 `FORBIDDEN`). 쇼퍼의 주문 목록·수락은 회원권 승인(`MembershipService.isApproved`)도 본다.
- JWT 는 서버에 저장하지 않는다(무상태, 7일). 로그아웃은 `users.fcm_token` 만 지운다.
- 로그인 응답은 `accessToken`, `role`, `approved`. 승인 전 쇼퍼도 로그인은 되고, 앱이 `approved=false` 를 보고 "인증 대기 중" 화면을 띄운다.
- 관리자 웹은 JWT 가 아니라 서버 세션을 쓴다(10장).

### 5.2 오류 응답

| 경우 | HTTP | code |
|---|---|---|
| 서비스가 던진 `BusinessException` | `ErrorCode` 에 정한 상태 | 그 코드 |
| `@Valid` 검사 실패 | 400 | `INVALID_INPUT` (메시지에 필드 이름) |
| 본문 JSON 이 깨짐, Content-Type 이 다름, 필수 파라미터·헤더·파트 없음, 타입 불일치 | 400 | `INVALID_INPUT` |
| 업로드 크기 초과 | 400 | `INVALID_INPUT` |
| 없는 경로 | 404 | `NOT_FOUND` |
| 지원하지 않는 메서드 | 405 | `NOT_FOUND` |
| 그 밖의 예외 | 500 | `INTERNAL_ERROR` (내용은 로그에만 남긴다) |

| 구분 | 오류 코드 (HTTP) |
|---|---|
| 공통 | `INVALID_INPUT`(400), `UNAUTHORIZED`(401), `FORBIDDEN`(403), `NOT_FOUND`(404), `INTERNAL_ERROR`(500) |
| 회원 | `EMAIL_DUPLICATED`(409), `NICKNAME_DUPLICATED`(409), `NICKNAME_NOT_ALLOWED`(400), `INVALID_CREDENTIALS`(401), `MEMBER_NOT_FOUND`(404), `MEMBERSHIP_NOT_APPROVED`(403), `INVALID_VERIFICATION_CODE`(400), `VERIFICATION_CODE_EXPIRED`(400), `TOO_MANY_REQUESTS`(429), `ADDRESS_LIMIT_EXCEEDED`(409) |
| 주문 | `ORDER_NOT_CANCELABLE`(409), `OUT_OF_DELIVERY_RANGE`(400), `INVALID_STATUS`(409) |
| 쇼퍼 | `ORDER_ALREADY_ASSIGNED`(409), `NOT_AT_STORE`(400), `ITEMS_PENDING`(409), `RECEIPT_MISMATCH`(400, 지금은 쓰는 곳 없음) |
| 후기 | `REVIEW_ALREADY_WRITTEN`(409) |

---

## 6. 주문 상태와 금액

```mermaid
stateDiagram-v2
    [*] --> PLACED: 고객 주문
    PLACED --> ASSIGNED: 쇼퍼 수락
    PLACED --> CANCELED: 고객 취소
    ASSIGNED --> SHOPPING: 매장 도착 (반경 200m 안)
    SHOPPING --> PAID: 결제 (모든 품목 처리, 전부 품절은 아님)
    SHOPPING --> CANCELED: 전 품목 품절 자동 취소
    PAID --> DELIVERING: 배송 출발
    DELIVERING --> COMPLETED: 문 앞 사진 업로드
    COMPLETED --> [*]
    CANCELED --> [*]
```

- 전이 규칙은 `order/domain/OrderStateMachine` 한 곳에 있다. 서비스는 이 클래스가 던진 `IllegalStateException` 을 `INVALID_STATUS`(고객 취소는 `ORDER_NOT_CANCELABLE`)로 바꾼다.
- 품목 상태: `PENDING → PICKED` 또는 `PENDING → SOLD_OUT`. 한 번 처리한 품목은 되돌릴 수 없고, 대체 상품은 없다.
- 고객 취소는 `PLACED` 에서만 된다.
- 배달 가능 거리: 매장에서 배송지까지 직선(하버사인) 거리가 `store.delivery_radius_km`(20km) 이하. 넘으면 견적은 `deliveryAvailable=false` 와 사유를 주고, 주문은 `OUT_OF_DELIVERY_RANGE` 로 거부한다.
- 한 번에 품목 100줄, 상품 금액 1,000만 원까지 받는다. 넘으면 견적·주문 모두 `INVALID_INPUT`(400)이다.

### 6.1 금액

`PriceCalculator`, `RefundCalculator`. 설정값은 `app_setting` 에서 읽는다.

| 항목 | 계산 |
|---|---|
| 상품 금액 | Σ(단가 × 수량) |
| 대행 수수료 | 상품 금액 × `fee_rate`(0.10) × (1 − 등급 할인율), 100원 단위로 올림 |
| 배송비 | `delivery_fee` 3,500원. `surcharge_on=true` 면 `surcharge_fee` 4,500원 |
| 승인 금액 | 상품 금액 + 수수료 + 배송비. 주문할 때 고정 |
| 품절 환불 | 품절 품목의 단가 × 수량. 수수료와 배송비는 그대로 |
| 전 품목 품절 | 자동 취소, 승인 금액 전액 환불 |
| 최종 금액 | 승인 금액 − 환불액. 결제(`PAID`) 때 확정 |

등급(`StampGrade`, 수령 완료 주문 1건에 Stamp 1개): WELCOME 0~2개 0% · SILVER 3~9개 10% · GOLD 10~19개 20% · VIP 20개 이상 30%. 할인은 대행 수수료에만 붙는다. 구간과 할인율은 `TODO(명세 11장)` 로 확정 전이다.

### 6.2 소분 구매

묶음 상품을 여러 고객이 낱개로 나눠 산다. 방 하나에 상품을 1~5개 담는다. 규칙 전체는 `docs/BigCart 소분 구매 서버 작업.md` 1장에 있다. 주문 상태는 새로 만들지 않았고, 방 상태(`split_room.status`)만 따로 있다.

```mermaid
stateDiagram-v2
    [*] --> OPEN: 방 만들기
    OPEN --> FULL: 모든 상품에서 주문 수량의 합 = 낱개 수
    OPEN --> CANCELED: 방장이 삭제, 마감(금요일 밤 12시)까지 안 참
    FULL --> CANCELED: 배송일 낮 12시까지 수락 없음, 품절로 모든 주문이 취소됨
    FULL --> [*]: 배송이 끝나도 FULL
```

- **참여**: 방에 주문하면 참여다. 주문은 `orders.split_room_id` 로 방과 이어지고, 품목은 고른 상품마다 한 줄(수량 = 낱개 수, 단가 = `split_room_product` 의 개당 가격)이다. 금액 계산과 저장은 일반 주문과 같은 `OrderPlacer` 가 한다.
- **수량**: 모인 수량과 인원은 저장하지 않는다. 방 행을 잠근 상태에서 취소되지 않은 주문의 품목을 상품마다 센다.
- **잠그는 순서**: 방이나 방의 주문을 바꾸는 요청은 고객·쇼퍼·자동 취소 모두 `SplitRoomMapper.lockRoom` 을 가장 먼저 부른다. 그다음은 주문, 상품, 고객 순서다. 트랜잭션은 `READ_COMMITTED` 다. MySQL 기본값은 첫 조회 시점을 계속 보여 줘서, 잠그기 전에 조회가 하나라도 있으면 기다리는 동안 바뀐 주문과 품목을 못 본다.
- **자동 취소**: `SplitRoomAutoCancelScheduler` 가 매분 닫을 방을 찾아 방마다 따로 트랜잭션을 열고, 잠근 뒤 조건을 다시 확인한다. 두 번 돌아도 결과가 같다.
- **시각**: 배송일과 마감은 `Clock` 빈으로 판단한다. 테스트는 `TestClock` 으로 날짜를 멈춘다.
- **배송 날짜와 시간**: 소분 주문은 방의 배송일만 있고 시간을 정하지 않는다(`delivery_time` 은 NULL). 일반 주문은 오늘부터 2주 후까지의 날짜와 11:00~20:00 정각 중 3시간 뒤부터의 시간을 고르고, 앱이 고른 시간을 그대로 보낸다. 요일 제한은 없다(`GET /api/delivery-slots`, `DeliverySchedule`). 앱이 보내기 전에 받은 일반 주문의 `delivery_date`·`delivery_time` 은 NULL 이다.

---

## 7. 쇼퍼 진행 단계

경로는 모두 `/api/shopper/orders/{orderId}/` 아래다.

| 단계 | API | 서버가 확인하는 것 | 결과 | 고객 알림 |
|---|---|---|---|---|
| 수락 | `accept` | 회원권 승인, `PLACED` 이고 담당 쇼퍼 없음 (조건부 UPDATE 로 한 명만 성공) | `ASSIGNED` | 알림함 + FCM |
| 매장 도착 | `arrive` (위도·경도) | 매장 반경(`store.arrive_radius_m`, 200m) 안 | `SHOPPING` | 알림함 + FCM |
| 담음 | `items/{orderItemId}/pick` | 장보기 중이고 품목이 `PENDING` | 품목 `PICKED` | FCM 만 (화면 갱신용) |
| 품절 | `items/{orderItemId}/sold-out` | 같음 | 품목 `SOLD_OUT`, 환불액 다시 계산. 전부 품절이면 `CANCELED` | 알림함 + FCM |
| 영수증 | `receipt` (JSON `matchedCount`, `recognizedTotal`, `itemPrices`) | 장보기 중, 숫자는 0 이상, `itemPrices` 의 키는 이 주문에서 `PICKED` 인 품목 | 앱(A03)이 낸 숫자 3가지 저장. 다시 보내면 통째로 덮어쓰고, 빠진 품목의 금액은 NULL 로 돌아감 | 없음 |
| 결제 | `pay` | 모든 품목 처리, 전부 품절은 아님 | `PAID`, 최종 금액 확정 | 알림함 + FCM |
| 배송 출발 | `depart` | `PAID` | `DELIVERING` | 알림함 + FCM |
| 문 앞 완료 | `door-delivered` (사진 `photo`) | 사진 필수 | `COMPLETED`, 고객 Stamp +1, 담은 수량만큼 상품 누적 주문 수 증가 | 알림함 + FCM |

- 영수증은 결제 조건이 아니다(결제 정책 B, 2026-12-14). 영수증 없이도 결제된다.
- 영수증 숫자는 기록만 하고 대조·금액 검증은 하지 않는다. 사진은 받지 않는다(2026-12-21). 기록한 금액은 참고용이라 결제·환불 계산에 쓰지 않는다. 쇼퍼 상세 응답에는 `receiptMatchCount`·`receiptTotal`, 품목별 `receiptPrice` 로 다시 내려준다.
- 수락한 뒤의 동작과 상세 조회는 담당 쇼퍼만 할 수 있다(아니면 403). 수락 전(`PLACED`) 상세는 승인된 쇼퍼도 볼 수 있고, 이때 고객 전화번호·요청 사항은 빼고 주소는 동네만 준다. 승인이 만료된 쇼퍼는 새 주문은 못 맡지만 이미 맡은 주문은 끝까지 처리한다.
- `GET /api/shopper/orders/available` 은 `PLACED` 상태인 주문(먼저 들어온 순), `GET /api/shopper/orders` 는 내가 맡은 주문이다.
- **배달비 정산**: `GET /api/shopper/settlements?period=DAY|WEEK|MONTH` 는 내가 그 기간(한국 날짜, 완료 시각 기준)에 완료한(`COMPLETED`) 주문 한 건마다 3,500원으로 계산한다. 하루는 주문별, 1주일(월~일)은 날짜별, 한 달은 주별로 준다. 달의 첫 주와 마지막 주는 그 달의 날짜로 자르고, 배달이 없는 날과 주는 뺀다. 상품값과 대행 수수료는 넣지 않고, 고객이 할증 배송비를 냈어도 같은 금액이다. 소분 주문은 배송지마다 주문이 따로라 배송지 한 곳이 한 건이다. 조회할 때 계산하고 저장하지 않으며, 송금 기능은 없다(SCRUM-122).
- **소분 주문**: 모집 중인 방의 주문은 목록에 없고 id 로 열거나 수락할 수도 없다. 다 찬 방은 목록에 1건(주문 id 가 가장 작은 것)만 보이고, 응답의 `splitRoom.orders` 에 방의 주문이 매장에서 가까운 순으로 모두 들어 있다. 수락 전에는 주소는 동네까지만, 거리는 null 로 준다. 수락·매장 도착·담음·품절·결제·배송 출발은 방의 주문 전체에 한 번에 적용되고, 영수증·문 앞 완료는 연 주문에만 적용된다. `splitRoom.status` 는 가장 덜 진행된 주문의 상태라서 모든 배송지를 마쳐야 `COMPLETED` 다. 상세의 품목은 방의 상품마다 1묶음이다. 한 상품이 품절이면 방의 주문에서 그 품목만 환불하고, 품목이 모두 품절된 주문만 취소한다. 모든 주문이 취소되면 방도 `CANCELED` 가 된다. 소분 주문은 상품 누적 주문 수를 올리지 않는다.
- **배송 중 위치와 배달 현황**(2026-12-23): 쇼퍼 앱은 배송 중에 10초마다 `POST /api/shopper/location` 으로 위도·경도를 보낸다. 서버는 그 쇼퍼에게 `DELIVERING` 주문이 있을 때만 마지막 위치와 받은 시각을 메모리에 두고 `{"delivering": true}` 를, 없으면 기억한 위치를 지우고 `false` 를 답한다(앱이 보내기를 멈춘다). 서버가 한 대라 DB 테이블은 없고, 서버를 다시 켜면 다음 위치가 올 때까지 추정으로 돌아간다.
- 고객의 `GET /api/orders/{orderId}` 는 `DELIVERING` 일 때 `delivery` 를 함께 준다. 길은 매장 → 나보다 먼저 받는 배송지 → 내 배송지를 직선으로 이은 것이고 내 배송지가 100% 다. 소분 주문의 배송 순서는 쇼퍼 화면과 같이 매장에서 가까운 순(같으면 주문 id 순)이다. 60초 안에 받은 위치가 있으면 다음 배송지까지 남은 직선거리로 쇼퍼를 놓고(`estimated` false), 없으면 마지막으로 아는 지점(출발 시각, 앞 배송지의 완료 시각, 그보다 나중에 받은 위치)에서 시속 20km 로 왔다고 추정한다(`estimated` true, 구간의 90% 까지). 한 구간은 0.3km 보다 짧게 보지 않는다. 지난 시간은 MySQL 에서 `TIMESTAMPDIFF` 로 구한다. 응답에는 쇼퍼 위치(%), 쇼퍼와 내 프로필 사진, 나보다 먼저 들를 남은 배송지 수(`remainingStopsBeforeMe`)만 있다. 쇼퍼의 좌표와 다른 고객의 이름·사진·주소는 없다(앱도 막대에 쇼퍼와 나만 그린다).

---

## 8. 알림 (알림함 + FCM)

```mermaid
sequenceDiagram
    participant S as 서비스 (트랜잭션 안)
    participant N as NotificationServiceImpl
    participant DB as MySQL
    participant E as fcmExecutor (2스레드, 큐 200)
    participant F as FCM HTTP v1
    S->>N: notify(userId, type, 제목, 본문, orderId)
    N->>DB: INSERT notification (같은 트랜잭션)
    N->>N: afterCommit 에 발송 등록
    Note over S,DB: 커밋. 롤백되면 여기서 끝나고 FCM 은 나가지 않는다
    N->>E: 발송 작업 (큐가 차면 요청 스레드가 직접 보낸다)
    E->>F: data 메시지 (type, orderId, title, body, userId, unreadCount), priority high
    F-->>E: 실패하면 한 번 더 보낸다
```

- 주문 상태 알림(`notifyOrderStatus`)은 고객에게만 간다. 쇼퍼는 회원권 심사 결과(알림함 + FCM)와 새 주문(FCM 만)을 받는다.
- 새 주문(`notifyNewOrder`)은 회원권 승인이 유효하고 FCM 토큰이 있는 쇼퍼 모두에게 간다. 소분 주문은 만들 때가 아니라 방이 다 찰 때 한 번 간다. 수락·고객 취소·자동 취소로 주문이 목록에서 빠지면 같은 쇼퍼들에게 제목 없는 FCM 을 보내 목록만 다시 불러오게 한다(`refreshAvailableOrders`).
- 소분 방이 바뀌면(만들기·참여·수량 수정·나가기·삭제·자동 취소, 품절로 주문이 하나라도 취소될 때) FCM 토큰이 있는 고객 모두에게 제목 없는 FCM(`type: SPLIT_ROOM_CHANGED`, `roomId`)을 보내 방 목록과 방 상세를 다시 불러오게 한다(`refreshSplitRooms`). 알림함에는 남기지 않는다. 방이 한 번 바뀔 때 로그인한 고객 기기 수만큼 보내므로 계정이 적은 테스트 서버에 맞춘 방식이다.
- FCM 우선순위는 두 가지다. 알림을 띄우는 메시지는 `FcmSender.send`(high), 알림을 띄우지 않는 소분 방 신호는 `FcmSender.sendSilent`(normal)로 보낸다. 알림 없는 메시지를 high 로 계속 보내면 FCM 이 그 기기의 우선순위를 낮추기 때문이다. 담음·수락 대기 목록 갱신은 제목이 없지만 아직 `send` 를 쓴다(`TODO:` 실제 FCM 으로 확인한 뒤 `sendSilent` 로 옮길지 정한다).
- FCM 은 데이터 메시지만 보낸다. `type` 은 `ORDER_STATUS_CHANGED`, `ITEM_STATUS_CHANGED`, `NOTICE` 중 하나이고, 앱은 열려 있는 주문 화면을 다시 조회한다.
- 모든 FCM 에 받는 회원 번호 `userId` 를 넣는다. 로그아웃이나 토큰 등록이 서버에 닿지 못하면 앞 계정의 푸시가 계속 오는데, 앱은 지금 로그인한 회원 것이 아니면 버린다.
- 알림함에 저장하는 FCM 에는 그 알림까지 센 안 읽은 알림 수 `unreadCount` 를 넣는다. 고객 앱이 앱 아이콘 숫자로 쓴다. 새 주문과 화면 갱신용 FCM 에는 없다.
- 담음(`pick`)은 알림함에 남기지 않고 FCM 만 보낸다(`refreshOrder`).
- 알림함 조회(`GET /api/notifications`)는 최근 50건. `read` 는 `notification.read_at` 이 있으면 `true` 다.
- 모두 읽음(`POST /api/notifications/read-all`)은 앱이 알림함을 열 때 부른다. `UPDATE notification SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL` 한 문장이라 본인 알림만 바뀌고, 이미 읽은 알림의 시각은 그대로다. 여러 번 불러도 결과가 같다(204).
- 알림 삭제(`DELETE /api/notifications/{notificationId}`)는 본인 알림만 지운다. `WHERE id = ? AND user_id = ?` 조건으로 한 번에 지워 주인까지 확인하고, 지운 행이 없으면 없는 알림과 남의 알림을 나누지 않고 404 `NOT_FOUND` 로 답한다.
- 토큰은 `PUT /api/members/me/fcm-token` 으로 등록하고 로그아웃 때 지운다. 등록할 때 같은 토큰을 가진 다른 회원의 토큰은 같은 트랜잭션에서 비운다. 그래서 한 폰에는 마지막으로 등록한 계정의 알림만 간다. 키 파일이 없으면 `LogOnlyFcmSender` 가 로그만 남긴다.

---

## 9. A02 후기 요약

```mermaid
flowchart LR
    D["상품 상세 조회"] --> Q{후기 5개 이상?}
    Q -- 아니오 --> NONE[요약 없음]
    Q -- 예 --> C[저장된 요약을 바로 응답]
    C --> T{"요약이 없거나<br/>그 뒤 후기가 5개 이상 늘었나?"}
    T -- 예 --> G["@Async 생성 요청<br/>reviewSummaryExecutor"]
    G --> GMS["GMS Chat Completions<br/>json_schema strict, 10초"]
    GMS --> V{3줄 검사 통과?}
    V -- 예 --> SAVE[(review_summary 저장)]
    V -- 아니오 --> RETRY[한 번 더 시도. 그래도 실패면 10분 뒤 조회 때 다시]
```

- 상품 상세 응답은 생성을 기다리지 않는다. 후기가 처음 5개가 된 직후에는 요약이 없고, 생성이 끝난 뒤 조회부터 보인다.
- 입력은 상품 이름과 최근 후기 100개, 출력은 제품 특징 두 문장(`feature`, `goodToKnow`)과 추천 대상 한 줄이다. 줄마다 50자 이하, 한 문장, "요" 또는 "분"으로 끝나야 통과하고, 어긋나면 자르거나 고치지 않고 실패로 본다. 통과하면 두 문장을 줄바꿈으로 이어 `features` 한 값으로 저장하고 앱에도 그대로 준다.
- 실행기는 2스레드, 큐 50, 넘치면 버린다(다음 조회 때 다시 요청). 같은 상품을 동시에 두 번 만들지 않게 막고, 큐에 겹쳐 쌓인 작업은 실행할 때 요약이 아직 필요한지 다시 확인해 모델을 한 번만 부른다(SCRUM-79).
- 프롬프트 원문은 `review/client/ReviewSummaryPrompt.java`, 제출용 사본은 `docs/prompts/A02_후기_3줄_요약.md`.
- 후기는 받은 품목(수령 완료 주문의 담은 품목)에만 품목당 1개 쓸 수 있다. 쓰거나 고치거나 지우면 `product` 행을 잠그고 평점 평균과 후기 수를 다시 계산한다.

---

## 10. 회원권 심사와 관리자 웹

```mermaid
sequenceDiagram
    participant SA as 쇼퍼 앱
    participant API as POST /api/shoppers/membership
    participant DB as shopper_membership
    participant AW as 관리자 웹 /admin
    SA->>API: 회원권 사진 (image/*)
    API->>DB: 새 줄 PENDING
    AW->>DB: 목록 조회 (사진은 관리자 세션에서만 열린다)
    AW->>DB: 승인 APPROVED 또는 반려 REJECTED + 사유
    AW-->>SA: 알림함 + FCM (NOTICE)
    Note over AW: 커밋 뒤 회원권 사진 파일 삭제
```

- 제출할 때마다 한 줄이 쌓이고 가장 최근 줄이 현재 상태다. 심사 중(`PENDING`)이거나 승인(`APPROVED`) 상태면 다시 제출할 수 없다(`INVALID_STATUS`).
- 승인은 심사일 + 1년(같은 날까지) 유효하다. 그다음 날부터는 SQL 이 `EXPIRED` 로 계산하고, 쇼퍼는 다시 제출해야 한다.
- 승인 여부(`isApproved`)는 로그인 응답의 `approved`, 쇼퍼 주문 목록·수락에서 쓴다.

관리자 웹 (`admin/`, Thymeleaf)

- `/admin/login`: `role=ADMIN` 계정만 들어간다(BCrypt 비밀번호). 성공하면 세션 id 를 새로 바꾸고(세션 고정 방지) 세션에 관리자 id 와 CSRF 토큰을 넣는다.
- `AdminSessionInterceptor`: `/admin/**`(로그인 화면 제외)에 걸린다. 세션이 없으면 로그인으로 보낸다. POST 는 폼의 `_csrf` 값이 세션 값과 같아야 한다(아니면 403).
- 회원권 사진: `GET /admin/memberships/{id}/photo` 로만 내려준다. `card_image_url` 의 저장 경로를 회원권 폴더 바로 아래 파일로 바꿔 읽고, 심사가 끝나 지워졌으면 404. 컨트롤러 매핑과 인터셉터는 같은 방식으로 주소를 해석해서, 주소를 `//`·`/./` 로 바꿔 써도 세션 검사를 건너뛰지 못한다(SCRUM-67).
- 화면: 회원권 목록 → 사진 확인 → 승인 또는 반려(사유 1~200자). 반려 알림 본문은 사유에 22자를 붙이므로 `notification.body`(255자) 안에 들어가게 200자로 막는다(SCRUM-68).
- 세션 쿠키는 `HttpOnly`·`Secure`·`SameSite=Lax` 이고, 세션 id 를 주소(`;jsessionid=`)로 넘기지 않는다. http 로 띄우는 `local` 프로필만 `Secure` 를 끈다(SCRUM-73).
- Spring Security 없이 세션과 인터셉터로만 막는다.

---

## 11. 찜 목록

고객이 상품을 찜해 두는 기능이다. 테이블은 `wishlist` 하나다. `(user_id, product_id)` 가 기본키라 같은 상품은 한 번만 들어가고, 시드 행은 없다. 찜한 시각 `created_at` 은 밀리초까지 저장해서 같은 초에 찜한 상품도 찜한 순서로 정렬한다. 같은 밀리초면 `product_id` 가 큰 상품이 먼저다.

| API | 하는 일 | 응답 |
|---|---|---|
| `GET /api/wishlist` | 내 찜 상품을 가장 최근에 찜한 순으로 준다. 모양은 상품 목록의 상품 한 개(`ProductListItemDto`)와 같다. 상품 수가 상한이라 페이지는 없다 | 200, 없으면 `[]` |
| `PUT /api/wishlist/{productId}` | 찜한다. 이미 찜한 상품이면 아무것도 바꾸지 않는다(찜한 시각도 그대로라 목록 순서가 안 바뀐다) | 204. 없는 상품과 푸드코트 메뉴는 404 `NOT_FOUND` |
| `DELETE /api/wishlist/{productId}` | 찜을 푼다. 찜하지 않은 상품이나 없는 상품이어도 같다 | 204 |

- 세 API 모두 고객만 부를 수 있다. 쇼퍼와 관리자는 403 `FORBIDDEN`, 토큰이 없으면 401 `UNAUTHORIZED` 다.
- PUT 과 DELETE 는 몇 번 불러도 같은 상태가 된다. 하트를 빠르게 두 번 누르거나 네트워크 재시도가 겹쳐도 상태가 뒤집히지 않도록 토글 API 는 두지 않았다. PUT 은 이미 찜했는지 먼저 조회하지 않고 `INSERT … ON DUPLICATE KEY UPDATE user_id = user_id` 한 문장으로 처리해서, 같은 요청이 동시에 와도 중복 행이 생기지 않는다.
- 없는 상품과 푸드코트 메뉴를 막는 기준은 상품 상세와 같다(`ProductServiceImpl.EXCLUDED_CATEGORIES`). DB 는 푸드코트를 모르므로 서버가 막는다.
- 상품 목록·상세 응답에는 찜 여부(`wished`)를 넣지 않았다. 두 API 는 로그인 없이 열려 있어서, 넣으려면 선택적 인증을 새로 만들어야 한다. 앱은 `GET /api/wishlist` 로 받은 상품 id 로 하트를 칠한다.
- A01 카탈로그와 관계가 없다. 찜은 `catalog_version` 을 올리지 않는다.
- 운영 DB 에는 `db-migration/2026-12-21_wishlist.sql` 을 먼저 실행한다(14장).

---

## 12. 장바구니

고객별 장바구니다. 테이블은 `cart_item` 하나이고 기본키는 `(user_id, product_id)`, 시드 행은 없다. 상품 이름과 가격은 저장하지 않고 조회할 때 `product` 에서 읽으므로 항상 지금 가격이 나온다. 상품은 두 매장 공통이라 매장도 저장하지 않는다. 담은 시각 `created_at` 은 밀리초까지 저장하고, 같은 밀리초면 `product_id` 가 작은 상품이 먼저다.

앱은 이 장바구니의 회원별 사본을 폰(Room)에 두고 화면에 보여 준다. 바꾼 상품은 폰에 먼저 저장한 뒤 PUT 이나 DELETE 로 하나씩 보내고, 다 보내면 GET 으로 받은 목록으로 사본을 맞춘다. 못 보낸 변경은 폰에 남겨 두었다가 다음에 다시 보낸다. 앱은 PUT 이 400 이나 404 면 그 변경을 버리고 서버 목록을 따른다.

| API | 하는 일 | 응답 |
|---|---|---|
| `GET /api/cart` | 내가 담은 상품을 먼저 담은 순으로 준다. 상품 목록의 상품 한 개(`ProductListItemDto`)와 같은 필드에 `quantity` 를 더한 모양(`CartItemDto`)이다. 페이지는 없다 | 200, 없으면 `[]` |
| `PUT /api/cart/{productId}` | 본문 `{"quantity": n}` 의 값으로 수량을 정한다. 더하는 것이 아니다. 담지 않은 상품이면 담고, 이미 담은 상품이면 수량만 바꾼다(담은 시각은 그대로라 목록 순서가 안 바뀐다) | 204. 수량이 없거나 1~999 밖이면 400 `INVALID_INPUT`, 없는 상품과 푸드코트 메뉴는 404 `NOT_FOUND` |
| `DELETE /api/cart/{productId}` | 뺀다. 담지 않은 상품이나 없는 상품이어도 같다 | 204 |

- 세 API 모두 고객만 부를 수 있다. 쇼퍼와 관리자는 403 `FORBIDDEN`, 토큰이 없으면 401 `UNAUTHORIZED` 다. 누구의 장바구니인지는 토큰으로만 정하고, 회원 id 를 요청으로 받지 않는다.
- PUT 이 최종 수량을 받으므로 같은 요청을 다시 보내도 수량이 늘지 않는다. `INSERT … ON DUPLICATE KEY UPDATE` 한 문장이라 같은 요청이 동시에 와도 중복 행이 생기지 않는다.
- 수량 범위는 주문 품목(`OrderItemRequestDto`)과 같다. 없는 상품과 푸드코트 메뉴를 막는 기준은 찜 목록과 같다(11장).
- 합계는 주지 않는다. 금액은 `POST /api/orders/quote` 가 맡는다(6장).
- 주문을 만들어도 서버는 장바구니를 비우지 않는다. 주문은 요청에 담긴 품목만 본다.
- 운영 DB 에는 `db-migration/2026-12-22_cart_item.sql` 을 먼저 실행한다(14장).

---

## 13. 업로드 파일

| 폴더 | 무엇 | 파일 이름 | 열 수 있는 사람 | 지우는 때 |
|---|---|---|---|---|
| `membership/` | 쇼퍼 회원권 사진 (`image/*` 만 받음) | `{userId}-{uuid}.{확장자}` | 관리자 세션 (`/admin/memberships/{id}/photo`) | 승인·반려 커밋 뒤 |
| `door/` | 문 앞 배달 사진 (`image/*` 만 받음) | `{orderId}-{uuid}.{확장자}` | 주소를 아는 누구나 | 롤백되면 새 파일 |
| `profile/` | 회원 프로필 사진 (`image/jpeg`·`image/png`·`image/webp` 만 받음) | `{userId}-{uuid}.{확장자}` | 주소를 아는 누구나 | 바꾸거나 지운 커밋 뒤 옛 파일, 롤백되면 새 파일 |

- 위치는 `bigcart.upload-dir`(운영은 Docker 볼륨 `uploads` 를 `/app/uploads` 에 연결).
- `WebMvcConfig` 는 허용 목록 폴더(`door`, `profile`)만 `/uploads/폴더/**` 주소로 내려준다. 폴더마다 위치를 따로 잡아, 주소를 `./`·`//`·`../` 로 바꿔 써도 그 폴더 밖 파일은 열리지 않는다. 새 업로드 폴더를 공개하려면 허용 목록에 넣어야 한다.
- DB 에는 `/uploads/폴더/파일명` 경로만 저장한다(`orders.delivery_photo_url`, `users.profile_image_url`, `shopper_membership.card_image_url`).
- 프로필 사진을 바꾸거나 지울 때는 `users` 행을 `FOR UPDATE` 로 잠그고 옛 주소를 읽는다. 같은 회원의 요청이 겹쳐도 DB 가 가리키는 파일 하나만 남는다.
- 영수증 사진은 받지 않는다(2026-12-21). 이전에 올라온 파일은 운영 볼륨의 `receipt/` 폴더에 남아 있다. 더는 공개하지 않으니 필요 없으면 직접 지운다.

---

## 14. DB

MySQL 8.4, `utf8mb4`, 시간대 `+09:00`. 컬럼 전체는 `db/01_schema.sql`, 설명과 ERD 는 `docs/BigCart DB 설계.md`.

| 테이블 | 내용 |
|---|---|
| `app_setting` | 키-값 설정: `fee_rate` 0.10, `delivery_fee` 3500, `surcharge_fee` 4500, `surcharge_on`, `catalog_version` |
| `users` | 고객·쇼퍼·관리자(`role`), BCrypt 비밀번호, 닉네임(UNIQUE), 프로필 사진 경로, `stamp_count`, `fcm_token` |
| `shopper_membership` | 회원권 제출 이력. 최신 줄이 현재 상태 |
| `store` | 매장 2곳: 좌표, 도착 반경 200m, 배달 반경 20km |
| `product` | 상품(두 매장 공통): 카테고리, 매장 구역(`zone`), 가격, 태그, 이미지, 누적 주문 수, 평점·후기 수 |
| `product_description` | 상품 설명(코스트코 몰 설명에서 배송 안내를 뺀 글자). 설명이 있는 상품만 1줄 |
| `product_notice` | 상품정보제공 고시 항목. 상품마다 코스트코 몰 표시 순서(`seq`)로 여러 줄 |
| `orders` | 주문: 상태, 소분 방 번호(일반 주문은 NULL), 배송지와 좌표, 배송 날짜와 시간(소분 주문은 시간이 NULL), 금액(상품·수수료·배송비·승인·환불·최종), 주문 때의 수수료율·할인율·할증 여부, 영수증 숫자(일치 품목 수·합계), 문 앞 사진 |
| `split_room` | 소분 방: 매장, 방장, 제목, 상태, 배송일, 모집 마감 |
| `split_room_product` | 소분 방에서 나누는 상품과 방을 만든 때의 묶음 가격·낱개 수·개당 가격 |
| `order_item` | 주문 품목: 주문 때의 상품 이름·단가, 품목 상태, 영수증 줄 금액(`receipt_price`) |
| `order_status_history` | 상태 변경 기록(누가, 언제) |
| `review` | 후기. 주문 품목당 1개(`uk_review_order_item`), 시드 후기는 `is_seed` |
| `review_summary` | A02 요약 캐시. 상품당 1줄, 만들 때의 후기 수(`based_on_count`) |
| `stamp_history` | Stamp 적립 기록. 주문당 1개(`uk_stamp_order`) |
| `notification` | 알림함 |
| `wishlist` | 고객이 찜한 상품. `(user_id, product_id)` 가 기본키 |
| `cart_item` | 고객별 장바구니와 수량(1~999). `(user_id, product_id)` 가 기본키 |
| `user_address` | 고객별 배송지. 최대 10개, 기본 배송지는 하나(`uk_user_address_default`) |

- **처음 만들 때**: `db/01_schema.sql` → `02_seed_base` → `03_seed_product` → `04_seed_review` → `05_seed_order` → `06_seed_product_detail`. MySQL 컨테이너는 볼륨이 비어 있을 때 한 번만 실행한다. 테스트는 Testcontainers 가 같은 파일을 넣는다.
- **운영 DB 변경**: 볼륨을 지울 수 없으므로 `db-migration/날짜_내용.sql` 을 VM 에서 손으로 실행한다. 지금까지 21개(`2026-12-14_remove_pickup`, `2026-12-17_add_user_nickname`, `2026-12-18_catalog_image_url`, `2026-12-19_recount_total_order_count`(선택, 누적 주문 수 다시 세기), `2026-12-20_notification_read_at`, `2026-12-20_store_coordinates`, `2026-12-21_wishlist`, `2026-12-21_product_detail`(실행 뒤 배포하고 `db/06_seed_product_detail.sql` 도 실행), `2026-12-21_drop_receipt_image_url`(새 서버를 배포한 뒤에 실행), `2026-12-22_cart_item`, `2026-12-22_user_address`, `2026-12-22_product_share_unit_count`, `2026-12-22_split_room`(이 넷은 새 서버를 배포하기 전에 실행), `2026-12-22_split_room_product`(배포하기 전에 실행), `2026-12-22_split_room_product_cleanup`(배포한 뒤에 실행), `2026-12-22_add_deli_products`(배포와 순서 상관없음), `2026-12-22_review_summary_features`(배포하기 전에 실행), `2026-12-22_review_summary_features_cleanup`(배포한 뒤에 실행), `2026-12-22_user_profile_image`(배포하기 전에 실행), `2026-12-22_delivery_time`(배포하기 전에 실행), `2026-12-22_delivery_time_cleanup`(배포한 뒤에 실행)). 스키마를 바꾸면 `01_schema.sql` 과 마이그레이션 스크립트를 함께 고친다.
- **시연용 소분 방**: `db-demo/split_rooms.sql` 을 마이그레이션과 같은 방법으로 실행한다. 실행한 날 기준 배송일로 방 3개가 새로 생긴다.
- **시연용 대량 후기**: `db-demo/reviews.sql` 을 같은 방법으로 실행한다. 가상 작성자 989명이 상품 400개에 후기 19,651개를 단다(신라면은 후기 4개 시연을 위해 뺐다). 여러 번 실행해도 결과가 같고, 시드 후기와 고객이 쓴 후기는 건드리지 않는다. AI 요약은 넣지 않으며 상품 상세를 열 때 서버가 만든다.
- **카탈로그 버전**: A01 카탈로그에 들어가는 상품 정보가 바뀌면 `app_setting.catalog_version` 을 올린다(시드 9). 앱은 버전이 다를 때만 전체를 다시 받는다. 수령 완료로 누적 주문 수(인기도)가 바뀌면 서버가 매일 04:00(KST)에 1 올린다. 지난 버전 이후 수령 완료된 주문이 없으면 그대로 둔다(`CatalogServiceImpl`, SCRUM-70).

---

## 15. 배포

```
앱 ──HTTPS──▶ Caddy(:443, 인증서 자동 발급) ──▶ app(:8080, Spring) ──▶ mysql(:3306, 내부망만)
                                                ├─ 볼륨 uploads → /app/uploads
                                                └─ /srv/bigcart/secrets → /app/secrets (읽기 전용, FCM 키)

master push (server/ 변경) ─▶ GitHub Actions: test-server (GitHub 러너에서 ./mvnw test)
   ─▶ 통과하면 deploy-server 가 VM 에 SSH ─▶ server/deploy.sh
   ─▶ docker compose -f compose.prod.yaml up -d --build ─▶ /api/catalog 응답 확인 (최대 90초)
```

- GCP VM 한 대, 도메인은 `{외부 IP}.sslip.io`. 비밀 값은 VM 의 `/srv/bigcart/.env` 에만 둔다.
- 서버 컨테이너 메모리 한도 1GB, 힙은 그 75%.
- Caddy 뒤에 있으므로 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 로 `X-Forwarded-*` 를 믿는다(Swagger 서버 주소가 https 로 나온다).
- 이미지 빌드에서는 테스트를 돌리지 않는다. 테스트는 GitHub Actions 의 `test-server` 작업이 돌리고, 통과해야 배포한다.
- 자세한 절차는 `docs/BigCart 서버 배포.md`.

---

## 16. API 목록

Swagger: `/swagger-ui.html` (OpenAPI JSON `/v3/api-docs`). 요청·응답 필드는 명세서 9장과 Swagger 를 본다.
로그인 열: `-` 필요 없음, `로그인` 역할 상관없음, `고객`·`쇼퍼` 그 역할만.

| 구분 | 메서드·경로 | 로그인 |
|---|---|---|
| 인증 | `POST /api/auth/signup`, `GET /api/auth/email-check`, `GET /api/auth/nickname-check`, `POST /api/auth/login` | - |
| 인증 | `POST /api/auth/find-email`, `POST /api/auth/password-reset/code`, `POST /api/auth/password-reset/verify`, `POST /api/auth/password-reset` | - |
| 인증 | `POST /api/auth/logout` | 로그인 |
| 회원 | `GET /api/members/me`, `PUT /api/members/me/nickname`, `PUT /api/members/me/profile-image`(multipart `image`), `DELETE /api/members/me/profile-image`, `PUT /api/members/me/fcm-token` | 로그인 |
| 매장·상품 | `GET /api/stores`, `GET /api/products`(`storeId`, `category`, `keyword`, `page`, `size` 1~100), `GET /api/products/{productId}` | - |
| 후기 | `GET /api/products/{productId}/reviews`(`sort` = `LATEST` 기본, `HIGHEST`, `LOWEST`) | - |
| 후기 | `POST /api/products/{productId}/reviews`, `PUT /api/reviews/{reviewId}`, `DELETE /api/reviews/{reviewId}` (고치기·지우기는 작성자만) | 고객 |
| A01 | `GET /api/catalog?version=` (최신이면 304) | - |
| 주문 | `POST /api/orders/quote`, `POST /api/orders`, `GET /api/orders`, `GET /api/orders/{orderId}`, `POST /api/orders/{orderId}/cancel`, `GET /api/delivery-slots` | 고객 |
| 소분 구매 | `GET /api/split-rooms/products`, `GET·POST /api/split-rooms`, `GET·DELETE /api/split-rooms/{roomId}`, `POST /api/split-rooms/{roomId}/quote`, `POST /api/split-rooms/{roomId}/orders`, `PATCH·DELETE /api/split-rooms/{roomId}/orders/me` | 고객 |
| 알림 | `GET /api/notifications`, `POST /api/notifications/read-all`, `DELETE /api/notifications/{notificationId}` (읽음·지우기는 본인 알림만) | 로그인 |
| 찜 | `GET /api/wishlist`, `PUT /api/wishlist/{productId}`, `DELETE /api/wishlist/{productId}` (찜하기·풀기는 여러 번 불러도 결과가 같다) | 고객 |
| 장바구니 | `GET /api/cart`, `PUT /api/cart/{productId}`, `DELETE /api/cart/{productId}` | 고객 |
| 배송지 | `GET /api/addresses`, `POST /api/addresses`, `PUT /api/addresses/{addressId}`, `DELETE /api/addresses/{addressId}`, `PUT /api/addresses/{addressId}/default` | 고객 |
| 회원권 | `POST /api/shoppers/membership`(multipart `image`), `GET /api/shoppers/membership` | 쇼퍼 |
| 쇼퍼 조회 | `GET /api/shopper/orders/available`, `GET /api/shopper/orders`, `GET /api/shopper/orders/{orderId}`, `GET /api/shopper/settlements` | 쇼퍼 (수락 대기 목록은 승인 필요) |
| 쇼퍼 동작 | `POST /api/shopper/orders/{orderId}/` + `accept`(승인 필요), `arrive`, `items/{orderItemId}/pick`, `items/{orderItemId}/sold-out`, `receipt`(JSON), `pay`, `depart`, `door-delivered`(multipart) | 쇼퍼 |
| 쇼퍼 위치 | `POST /api/shopper/location` (배송 중에만 기억, 응답 `{delivering}`) | 쇼퍼 |
| 관리자 웹 | `GET /admin`, `GET·POST /admin/login`, `POST /admin/logout`, `GET /admin/memberships`, `GET /admin/memberships/{id}/photo`, `POST /admin/memberships/{id}/approve`, `POST /admin/memberships/{id}/reject` | 관리자 세션 |

---

## 17. 테스트

실행: `cd server && ./mvnw test` (Docker 필요). Testcontainers 가 MySQL 8.4 컨테이너를 띄우고 `db/01~06` 을 넣는다. 2026-12-22 프로필 사진을 더한 뒤 기준 35개 클래스 264개 모두 통과(로컬 Mac, 1분 59초). 2026-12-23 배달 현황을 더한 뒤 37개 클래스 318개 모두 통과(Windows, `surefire:test` 로 3묶음으로 나눠 실행).

| 종류 | 테스트 | 내용 |
|---|---|---|
| 단위 | `OrderStateMachineTest`, `PriceCalculatorTest`, `RefundCalculatorTest`, `DeliveryRangeCheckerTest`, `StampGradeTest` | 상태 전이, 금액·환불, 20km 경계, 등급 경계 |
| 단위 | `DeliveryProgressTest` | 배달 현황: 방금 받은 위치로 놓기, 위치가 없을 때 시간으로 추정, 앞 배송지를 마친 뒤 다시 추정, 가까운 이웃의 최소 구간 |
| 단위 | `DeliveryScheduleTest`, `SplitRoomScheduleTest`, `SplitUnitPriceTest` | 일반 주문의 배송 날짜와 시간, 소분 방의 배송일·모집 마감·자동 취소 시각, 개당 가격 올림 |
| 단위 | `NicknameTest`, `PasswordResetStoreTest`, `JwtProviderTest`, `LoginUserArgumentResolverTest`, `GlobalExceptionHandlerTest` | 비속어, 인증번호 만료·요청 제한, 토큰, 인증 해석, 오류 응답 |
| 단위 | `ChatCompletionsReviewSummaryClientTest`, `CatalogServiceImplTest` | A02 응답 파싱·검사, 태그 나누기 |
| 통합 | `AuthApiIntegrationTest`, `ProfileImageApiIntegrationTest`, `OrderApiIntegrationTest`, `ShopperOrderApiIntegrationTest`, `ShopperSettlementApiIntegrationTest`, `ProductApiIntegrationTest`, `CatalogApiIntegrationTest`, `ReviewApiIntegrationTest`, `ReviewSummaryIntegrationTest`, `NotificationApiIntegrationTest`, `MembershipAdminIntegrationTest`, `WishlistApiIntegrationTest`, `CartApiIntegrationTest`, `AddressApiIntegrationTest`, `ServerApplicationTests` | 실제 MySQL + `MockMvcTester` 로 API 흐름(동시 수락, 전 품목 품절, 커밋 뒤 FCM, 관리자 승인·반려, 찜의 중복 요청·고객별 분리, 장바구니의 고객별 분리·최종 수량 등) |
| 통합 | `OrderDeliveryApiIntegrationTest`, `SplitRoomApiIntegrationTest`, `ShopperSplitRoomApiIntegrationTest`, `SplitRoomFlowIntegrationTest` | 일반 주문의 배송 시간, 소분 방의 참여·수정·나가기·자동 취소, 쇼퍼의 방 단위 처리, 방 만들기부터 배달 완료까지. 동시에 참여, 동시에 수락, 수락과 자동 취소가 겹치는 경우도 본다 |
| 통합 | `OrderDeliveryProgressApiIntegrationTest` | 쇼퍼 위치 받기(배송 중에만 기억, 잘못된 좌표·고객 거절)와 주문 상세의 배달 현황(일반 주문, 소분 주문에서 먼저 들를 남은 배송지 수와 다른 고객 정보가 없는 것, 취소된 주문 제외, 다른 상태에서는 null) |
| 통합 | `AdminSessionCookieIntegrationTest` | 실제 Tomcat 에 관리자 로그인을 보내 세션 쿠키 속성과 이동 주소 확인 |

- 테스트 이름은 한글 메서드 이름이다(예: `접수_상태면_취소되고_배정_후에는_ORDER_NOT_CANCELABLE이다`).
- 외부 호출 대체: FCM·메일은 `@MockitoBean`, GMS 는 가짜 `ReviewSummaryClient`. `src/test/resources/config/application.properties` 가 실제 키를 비운다.
- 통합 테스트의 로그인 사용자는 개발용 헤더(`X-User-Id`, `X-User-Role`)로 넣는다.
- 날짜에 따라 결과가 바뀌는 테스트는 `TestClockConfig` 로 시계를 2026-12-22(화) 10시에 멈춘다.

---

## 18. 남은 TODO와 알려진 문제

코드에서 `TODO` 로 검색한다 (2026-12-19 기준).

- 앱이 아직 보내는 `receiveType`·`lockerId` 와 응답의 `receiveType`·`lockerName`: 앱에서 필드를 지우면 서버도 지운다.
- 앱이 모두 배송 날짜와 시간을 보내게 되면 필수로 바꾸기 (`CreateOrderRequestDto`, 2026-12-22 추가).
- 앱 `ApiErrorCode` 에 `DELIVERY_SLOT_CLOSED` 와 소분 구매 코드 4개 추가를 요청하기 (`ErrorCode`, 2026-12-22 추가).
- 새 주문을 쇼퍼에게 알리기 (`OrderServiceImpl`).
- 비밀번호를 바꿔도 전에 발급한 JWT 는 만료(7일)까지 쓸 수 있다 (`AuthServiceImpl`, SCRUM-78).
- FCM `UNREGISTERED` 토큰 정리 (`HttpV1FcmSender`, SCRUM-86). 실제 FCM 으로 검증할 수 없어 SCRUM-71 에서 뺐다.
- Stamp 등급 구간 확정 (`StampGrade`, 명세 11장).
- `PageResponseDto` 를 `global` 로 옮기기.
- `ErrorCode` 의 "앱 ApiErrorCode 에 추가를 요청한다" TODO 4개는 앱에 이미 반영돼 지워도 된다(SCRUM-80). `TOO_MANY_REQUESTS` 는 아직 앱에 없다(SCRUM-78).

2026-12-19 점검에서 나온 문제. Jira 에 `서버점검` 라벨로 올렸다(SCRUM-67~81). 고친 코드가 master 에 들어가면 이 표에서 지운다. SCRUM-67(회원권 사진 주소 우회)과 SCRUM-68(반려 사유 234자 이상이면 500)은 `b4bf05c` 에서 고쳐 지웠다. SCRUM-74·75 와 SCRUM-70·73·77·78·79(`925d49b`)도 고쳐서 지웠다. SCRUM-71(같은 FCM 토큰이 여러 계정에 남음)도 고쳐서 지웠다(`9c8c76f`). SCRUM-69(알림 읽음 처리 없음)도 고쳐서 지웠다. 전후 비교는 `portfolio/server/` 에 있다.

| 문제 | 위치 | 영향 | Jira |
|---|---|---|---|
| FCM 호출에 연결·응답 타임아웃이 없다 | `HttpV1FcmSender` | FCM 이 느리면 발송 스레드(큐가 차면 요청 스레드)가 묶임 | SCRUM-72 |
| 중복 상수, 지난 주석, 끝난 TODO, 안 쓰는 값, 검색어 LIKE 이스케이프 | 여러 곳 | 동작 영향 없음 | SCRUM-80 |
| 명세서 서버 부분(기술 스택, 내 정보 API)이 지금 코드와 다르다 | `docs/BigCart 개발 명세서.md`, `CLAUDE.md` | 문서를 믿고 작업하면 어긋남 | SCRUM-81 |

---

## 19. 배송지 목록

고객별 배송지다. 테이블은 `user_address`, 시드 행은 없다. 주문과 연결하지 않고 주문할 때 주소를 `orders.address` 에 복사하므로, 배송지를 고치거나 지워도 지난 주문은 그대로다. 좌표는 저장하지 않는다. 앱이 주소로 좌표를 찾아 견적·주문에 보낸다.

| API | 하는 일 | 응답 |
|---|---|---|
| `GET /api/addresses` | 내 배송지. 기본 배송지가 먼저, 나머지는 추가한 순서 | 200, 없으면 `[]` |
| `POST /api/addresses` | 추가. 첫 배송지는 기본이 된다 | 201 과 배송지. 10개가 차 있으면 409 `ADDRESS_LIMIT_EXCEEDED` |
| `PUT /api/addresses/{addressId}` | 내용 수정. 기본 여부는 그대로 | 200 과 배송지 |
| `DELETE /api/addresses/{addressId}` | 삭제. 기본 배송지를 지우면 가장 먼저 추가한 것이 기본이 된다 | 204 |
| `PUT /api/addresses/{addressId}/default` | 기본 배송지로 지정 | 204 |

- 고객만 부를 수 있다(다른 역할 403, 토큰 없으면 401). 없거나 남의 배송지는 똑같이 404 `NOT_FOUND` 다.
- 필수: `label`(20자), `zonecode`(숫자 5자리), `roadAddress`(150자). 선택: `detail`(100자), `recipientName`(50자), `recipientPhone`(20자). 어긋나면 400 `INVALID_INPUT`. 도로명과 상세를 공백으로 이어도 주문 주소 255자에 들어간다.
- 추가·삭제·기본 지정은 회원 행을 잠그고 처리해서, 동시에 추가해도 10개를 넘지 않는다. 기본 배송지가 둘이 되는 것은 DB 도 막는다.
- 운영 DB 에는 `db-migration/2026-12-22_user_address.sql` 을 먼저 실행한다(14장).
