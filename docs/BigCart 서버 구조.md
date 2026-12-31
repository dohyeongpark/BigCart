# BigCart 서버 구조

> 기준: 2026-12-24 `master` 최종 코드.
> 배포 절차는 `docs/BigCart 서버 배포.md`, 테이블·컬럼·시드는 `docs/BigCart DB 설계.md`, 요구사항과 오류 코드는 `docs/BigCart 개발 명세서.md`, 앱 구조는 `docs/code-overview.md` 를 본다. API 요청·응답 필드는 로컬 서버의 Swagger 에서 본다(운영 서버에서는 꺼져 있다).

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
- Spring Security 필터 체인 없이 `AuthUser` 인자 해석기(`@LoginUser`)로 인증하고, FCM 은 Firebase Admin SDK 없이 HTTP v1 API 를 직접 부른다.
- **규모**: 앱 API 70개(로그인 필요 57개) + 관리자 웹 14개, 테이블 23개, 매퍼 XML 16개, Java 약 15,000줄, 테스트 클래스 103개(2026-12-31 서버 테스트 실행 기준).
- **역할**: 서버 전체, 금액 계산, 주문 상태 전이, A02, 관리자 웹은 B(박도형). 앱은 서버가 준 금액과 상태를 표시만 한다.

```
server/
├─ src/main/java/com/bigcart/server/
│  ├─ global/                                  auth(JWT·@LoginUser), config, error(ErrorCode·전역 예외 처리), image(사진 다시 만들기), validation(글자 칸 검사), web(요청 크기 상한·응답 헤더)
│  ├─ auth/ member/ membership/ admin/         가입·로그인, 내 정보, 쇼퍼 회원권, 관리자 웹
│  ├─ store/ product/ catalog/ review/         매장, 상품, A01 카탈로그, 후기와 A02 요약
│  ├─ order/ splitroom/ shopper/ stamp/        고객 주문, 소분 구매, 쇼퍼 진행, Stamp
│  └─ notification/ wishlist/ cart/ address/ setting/   알림, 찜 목록, 장바구니, 배송지, 설정값
├─ src/main/resources/
│  ├─ mapper/            MyBatis XML (기능별 폴더)
│  ├─ db/                01_schema.sql (스키마. 빈 DB 를 처음 만들 때만 실행)
│  ├─ templates/admin/   login.html, memberships.html, memberships-approved.html, review-reports.html
│  └─ nickname/          닉네임 금지어·허용어 목록
├─ db-seed/              02_seed_base ~ 06_seed_product_detail (시드. 로컬·테스트 DB 에만 자동으로 들어가고 jar 에는 없다)
├─ db-migration/         운영 DB 에 손으로 적용하는 변경 SQL
├─ db-demo/              시연용 데이터 SQL (소분 방, 대량 후기, 누적 주문 수)
├─ compose.yaml          로컬 MySQL
├─ compose.prod.yaml     운영 (MySQL + 서버 + Caddy)
└─ Dockerfile, Caddyfile, deploy.sh, backup.sh
```

---

## 2. 빌드와 설정

| 파일 | 내용 |
|---|---|
| `pom.xml` | Spring Boot 4.2.0 부모, Java 21, 라이브러리 버전 |
| `src/main/resources/application.properties` | 공통 설정. 비밀 값은 모두 환경 변수로 받는다 |
| `src/main/resources/application-local.properties` | `local` 프로필: `server/.env` 를 읽어 로컬 MySQL 에 접속, 개발용 헤더 인증을 켠다 |
| `src/test/resources/config/application.properties` | 테스트에서 AI API·FCM·메일 키를 비워 외부 호출을 막는다. 관리자 계정 환경 변수는 `pom.xml` 의 surefire 설정이 테스트 JVM 에서 뺀다 |
| `compose.yaml` / `compose.prod.yaml` | 로컬 MySQL / 운영 전체 구성 |
| `Dockerfile` | 2단계 빌드(Maven → temurin 21 JRE). 이미지 빌드에서는 테스트를 건너뛴다 |
| `deploy.sh` | VM 에서 운영 구성을 다시 띄우고 응답을 확인한다. 자동 배포가 SSH 로 실행한다 |
| `backup.sh` | VM 에서 DB 덤프와 업로드 파일 묶음을 만들어 Cloud Storage 버킷에 올린다. `install gs://<버킷-이름>` 으로 crontab 에 등록하면 매일 한국 시간 03:30 에 돈다(`docs/BigCart 서버 배포.md` 7장) |
| `../.github/workflows/server.yml` | master 에 `server/` 변경이 올라오면 테스트 후 VM 에 자동 배포(GitHub Actions) |

로컬 실행: `cd server && docker compose up -d` 로 MySQL 을 띄우고 `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` (IntelliJ 는 활성 프로필 `local`). 시연 계정은 `docs/BigCart DB 설계.md` 1장. 관리자 웹 계정은 시드에 없으니 `server/.env` 에 `BIGCART_ADMIN_EMAIL`·`BIGCART_ADMIN_PASSWORD` 를 넣고 서버를 띄운다(10장).

| 설정 키 | 기본값 | 내용 |
|---|---|---|
| `bigcart.jwt.secret` | 환경 변수 `BIGCART_JWT_SECRET` | 32바이트 이상. 비면 실행할 때마다 임의 키를 만든다(로컬·테스트) |
| `bigcart.jwt.expiration` | `P7D` | 토큰 유효 기간 7일. 재발급 API 는 없다. 비밀번호를 재설정하면 그전 토큰은 만료 전에도 무효다(5.1) |
| `bigcart.auth.dev-header-enabled` | `false` (`local` 프로필과 통합 테스트는 `true`) | 토큰 없이 `X-User-Id`·`X-User-Role` 헤더로 로그인 사용자를 정한다. 켜져 있으면 서버가 뜰 때 경고 로그를 남긴다. 운영 구성(`compose.prod.yaml`)은 `false` 로 고정한다 |
| `springdoc.api-docs.enabled` / `springdoc.swagger-ui.enabled` | `false` (`local` 프로필은 `true`) | Swagger 화면(`/swagger-ui.html`)과 OpenAPI 문서(`/v3/api-docs`)를 열지. 둘 다 로그인 없이 열리므로 꺼 두고, 꺼지면 404 다. 운영 구성은 환경 변수 `SPRINGDOC_API_DOCS_ENABLED`·`SPRINGDOC_SWAGGER_UI_ENABLED` 를 `false` 로 고정한다 |
| `bigcart.auth.log-verification-code` | `false` (`local` 프로필은 `true`) | 메일 계정이 없을 때 인증번호를 서버 로그에 남길지. 운영 구성은 `false` 로 고정한다 |
| `bigcart.admin.email` / `password` | 환경 변수 `BIGCART_ADMIN_EMAIL` / `BIGCART_ADMIN_PASSWORD` | 둘 다 있으면 서버가 뜰 때 그 이메일의 관리자 계정을 만든다. 이미 있는 계정은 그대로 둔다(10장) |
| `bigcart.upload-dir` | `uploads` (운영 `/app/uploads` 볼륨) | 업로드 파일 폴더 |
| `spring.servlet.multipart.max-file-size` / `max-request-size` | 10MB / 20MB | 넘으면 400 `INVALID_INPUT` |
| `spring.servlet.multipart.resolve-lazily` | `true` | multipart 본문은 컨트롤러가 사진을 꺼낼 때 읽는다. `@LoginUser` 가 먼저 확인되므로 로그인하지 않은 요청의 사진은 받지 않고 401 로 끝난다 |
| `bigcart.request.max-body-size` | `64KB` | 사진 올리기를 뺀 요청의 본문 상한. 넘으면 본문을 읽지 않고 400 `INVALID_INPUT`(5.2) |
| `server.tomcat.max-http-form-post-size` | `64KB` | 폼(관리자 웹)으로 받는 값의 상한. 위 상한과 맞춘다 |
| `bigcart.fcm.credentials-path` | 환경 변수 `BIGCART_FCM_CREDENTIALS` | Firebase 서비스 계정 키 경로. 비면 FCM 대신 로그만 남긴다 |
| `bigcart.fcm.connect-timeout` / `read-timeout` | `PT3S` / `PT10S` | FCM 호출의 연결·응답 타임아웃. 응답 10초는 FCM 문서의 "보내기 요청 타임아웃은 10초 이상"을 따랐다. 넘기면 연결 오류로 보고 한 번 다시 보낸다(8장) |
| `bigcart.fcm.queue-capacity` | `1000` | 발송을 기다리는 푸시 수의 상한. 차면 새 푸시를 버리고, 절반을 넘으면 제목 없는 신호부터 버린다 |
| `bigcart.fcm.max-queue-wait` / `retry-delay` | `PT1M` / `PT10S` | 이보다 오래 기다린 푸시는 보내지 않고 버린다 / 다시 보내기 전에 기다리는 시간 |
| `bigcart.fcm.shutdown-wait` / `stats-interval` | `PT15S` / `PT1M` | 서버가 내려갈 때 남은 푸시를 보내려고 기다리는 시간(`compose.prod.yaml` 의 `stop_grace_period` 30초보다 짧아야 한다) / 버린 건수·실패를 모아 로그로 찍는 간격 |
| `bigcart.notification.retention-days` | `90` | 알림함에 두는 날 수. 지난 알림은 매일 새벽 4시 45분에 지운다 |
| `bigcart.membership.max-pending` | `500` | 전체 회원권 심사 대기 건수 상한. 차 있으면 새 사진을 받지 않는다(503 `MEMBERSHIP_REVIEW_BUSY`) |
| `bigcart.membership.renewal-window-days` | `30` | 만료 며칠 전부터 갱신 사진을 받는지 |
| `bigcart.membership.revoke-grace-days` | `7` | 관리자가 승인을 취소한 날부터 며칠 동안 그대로 주문을 받게 둘지. 효력은 그다음 날 생긴다 |
| `bigcart.review.report-daily-limit` | `10` | 한 회원이 최근 24시간 동안 할 수 있는 후기 신고 수. 넘으면 429 `REVIEW_REPORT_LIMIT_EXCEEDED` |
| `bigcart.ai.api-key` / `model` / `url` / `timeout` | `AI_API_KEY` / `AI_MODEL`(비우면 `gpt-5.4-nano`) / `AI_API_URL`(비우면 OpenAI 주소) / 10초 | 키가 비면 A02 요약을 만들지 않는다. OpenAI 호환 Chat Completions 주소면 바꿔 쓸 수 있다 |
| `bigcart.ai.daily-call-limit` | `1000` | 하루(한국 날짜)에 AI API 를 부르는 횟수 상한. 재시도도 센다. 차면 다음 날까지 요약을 만들지 않는다. 0 이면 부르지 않는다(9장) |
| `bigcart.ai.breaker-failures` / `breaker-pause` | `5` / `PT30M` | 요약 생성이 이만큼 연달아 실패하면 이 시간 동안 모든 상품의 생성을 멈춘다. 서버 메모리에만 있어 서버가 다시 뜨면 풀린다 |
| `bigcart.ai.min-regenerate-interval` | `PT10M` | 같은 상품의 요약을 다시 만들기까지 두는 최소 간격. 후기를 계속 고쳐 호출을 늘리는 것을 막는다 |
| `bigcart.review.write-window-days` / `edit-window-days` | `30` / `90` | 배달 완료일부터 후기를 쓸 수 있는 날 수 / 고칠 수 있는 날 수. 지우기는 기한이 없다(9장) |
| `spring.mail.username` / `password` | `MAIL_USERNAME` / `MAIL_PASSWORD` | Gmail SMTP. 비면 인증번호를 보내지 못해 비밀번호 재설정 요청이 500 `INTERNAL_ERROR` 다. `bigcart.auth.log-verification-code=true`(로컬)일 때만 메일 대신 서버 로그에 남긴다 |

---

## 3. 아키텍처 원칙

코드 전체에 반복되는 규칙이다.

1. **금액과 상태는 서버만 정한다.** 견적(`POST /api/orders/quote`)과 주문(`POST /api/orders`)은 같은 계산(`OrderPlacer.price`)을 거치고, 소분 주문도 이 계산을 쓴다. 앱이 보낸 금액은 계산에 쓰지 않는다(주문 요청의 `expectedAmount` 는 서버 계산과 같은지 비교만 한다). 주문할 때 상품 이름·단가·수수료율·할인율·할증 여부를 주문 행에 복사해 두므로 나중에 가격이나 설정이 바뀌어도 주문 금액은 그대로다.
2. **규칙은 순수 Java 클래스에 둔다.** 상태 전이(`OrderStateMachine`), 금액(`PriceCalculator`), 환불(`RefundCalculator`), 배달 거리(`DeliveryRangeChecker`), 등급(`StampGrade`), 닉네임 검사(`Nickname`)는 Spring·DB 없이 단위 테스트한다. 서비스는 그 결과를 DB 와 알림에 반영한다.
3. **상태 변경은 두 겹으로 막는다.** 쇼퍼 동작은 주문 행을 `SELECT … FOR UPDATE OF o` 로 잠그고, 상태를 바꾸는 UPDATE 에는 `WHERE status = 이전 상태` 조건을 붙인다. 바뀐 행이 0이면 `INVALID_STATUS`(수락 경쟁이면 `ORDER_ALREADY_ASSIGNED`)로 거부한다. 소분 주문이면 주문보다 방 행을 먼저 잠근다(6.2). 수락을 뺀 쇼퍼 동작은 잠그기 전에 잠그지 않는 조회로 담당 쇼퍼인지 확인한다. 남의 주문 번호로 불러도 그 주문과 방은 잠기지 않고 `FORBIDDEN` 이다.
4. **상태가 바뀔 때마다 `order_status_history` 에 한 줄을 남긴다.**
5. **알림은 커밋 뒤에만 보낸다.** 알림함 행은 같은 트랜잭션에 쓰고, FCM 은 커밋이 끝난 뒤 별도 스레드에서 보낸다. 롤백되면 FCM 도 나가지 않는다.
6. **오류 응답은 한 가지 모양이다.** 서비스는 `BusinessException(ErrorCode)` 만 던지고 응답은 항상 `{"code": …, "message": …}` 다. 코드 이름은 앱 `ApiErrorCode`(`android/core` 의 `network/ApiResult.kt`)와 1:1 로 맞춘다.
7. **SQL 은 매퍼 XML 에만 둔다.** 스키마는 `db/01_schema.sql` 이 기준이고, 운영 DB 변경은 `db-migration/` 스크립트로 한다. ORM 자동 생성은 쓰지 않는다.
8. **외부 키가 없어도 돈다.** FCM(`FcmSender`)은 키가 비면 로그만 남기는 구현이 뜬다. 인증번호 메일(`VerificationCodeSender`)은 메일 계정이 비면 오류로 답하는 구현이 뜨고, 로컬처럼 `bigcart.auth.log-verification-code=true` 일 때만 로그에 남기는 구현이 뜬다(운영 로그에 인증번호가 남지 않게). AI API 키가 비면 요약 카드만 빠진다. 로컬과 테스트는 외부 키 없이 돈다.

---

## 4. 패키지와 계층

- 계층: `controller → service(인터페이스 + Impl) → mapper(인터페이스 + XML)`. 다른 기능이 필요하면 그 기능의 서비스 인터페이스를 부른다(예: `NotificationService`, `StampService`, `MembershipService`, `ProductService`, `MemberAccountService`, `SettingService`). 공유 상수·페이지 규칙은 `product/domain` 의 `ProductVisibility`·`ProductPageRule` 에 둔다. 컨트롤러는 매퍼를 부르지 않는다. 이 경계는 `FeatureBoundaryTest`(ArchUnit)가 지킨다. SQL 이 다른 기능 테이블을 JOIN 하는 것은 Java 의존이 아니라서 그 테스트 밖이다.
- 이름: 요청·응답·DB 행 모두 `…Dto`(DB 행은 `…RowDto`), 서비스 구현은 `…ServiceImpl`. 순수 규칙은 각 기능의 `domain/`.

| 패키지 | 주요 클래스 | 하는 일 |
|---|---|---|
| `global/auth` | `JwtProvider`, `LoginUserArgumentResolver`, `AuthUser`, `Role`, `LoginAttemptLimiter`, `TokenVersionReader` | JWT 발급·검증(토큰 버전 포함), `AuthUser` 파라미터에 로그인 사용자 주입, 역할 검사, 로그인 시도 제한 |
| `global/config` | `WebMvcConfig`, `PasswordConfig`, `OpenApiConfig`, `ClockConfig` | 인자 해석기 등록, 공개 업로드(`/uploads/door`, `/uploads/profile`) 제공, BCrypt, Swagger, 배송 마감을 판단하는 시계(한국 시각) |
| `global/error` | `ErrorCode`(41개), `BusinessException`, `GlobalExceptionHandler` | 오류 코드와 응답 변환 |
| `global/image` | `ImageReencoder` | 올라온 사진(JPEG·PNG)을 디코드해 JPEG 로 다시 만든다. EXIF 방향을 반영하고 EXIF 는 뺀다(13장) |
| `global/validation` | `@PlainText`, `PlainTextValidator` | 다른 사람 화면에 보이는 한 줄 글자 칸 검사: 줄바꿈 같은 제어 문자와 보이지 않는 서식 문자를 받지 않고, 보이는 글자가 하나는 있어야 한다. 배송지(19장)와 주문·소분 참여의 `address`·`requestNote`, 소분 방 제목에 붙는다 |
| `global/validation` | `@PlainMultilineText`, `PlainMultilineTextValidator` | 줄바꿈을 쓸 수 있는 글자 칸 검사: 줄바꿈(`\n`, `\r\n`)만 받고 탭 같은 제어 문자와 방향 문자·보이지 않는 서식 문자는 받지 않는다(이모지 사이의 결합자는 받는다). 보이는 글자가 하나는 있어야 한다. 후기 본문에 붙는다(9장) |
| `global/web` | `RequestBodyLimitFilter`, `ResponseHeaderInterceptor`, `JsonErrorReportValve`, `TomcatErrorReportConfig` | 요청 본문 크기 상한(5.2), `/uploads/**` 와 `/admin/**` 응답 헤더(`X-Content-Type-Options: nosniff`, 관리자 웹은 `Cache-Control: no-store` 도), Spring 에 닿기 전에 Tomcat 이 거절한 요청의 JSON 오류 본문(5.2) |
| `auth` | `AuthServiceImpl`, `PasswordResetStore`, `MailVerificationCodeSender`, `FindEmailAttemptLimiter`, `WithdrawalServiceImpl` | 가입, 중복 확인, 로그인·로그아웃, 이메일 찾기(접속 주소마다 10분에 5번), 비밀번호 재설정(인증번호 3분·회원당 10분에 3번·틀림 5번까지, 재설정 토큰 10분, 서버 메모리에 보관. 메일을 보내지 못한 요청은 횟수에 세지 않는다), 회원 탈퇴(5.1). 비밀번호는 UTF-8 72바이트 이하 |
| `member` | `MemberServiceImpl`, `MemberAccountServiceImpl`, `ProfileImageStorage`, `domain/Nickname`, `domain/NicknameCharacters`, `domain/Profanity`, `domain/NameMasker`, `domain/MemberName`, `domain/WithdrawnMember` | 내 정보(Stamp·등급 포함), 이름·휴대폰 번호 수정, 닉네임 변경(화면을 깨뜨리는 글자 거절), 프로필 사진 올리기·바꾸기·지우기, FCM 토큰 등록, 남에게 보이는 이름(닉네임, 없으면 가린 실명. 탈퇴한 회원은 "탈퇴한 회원"), 탈퇴한 회원 행에 넣는 값. 가입·로그인·탈퇴·관리자 계정은 `MemberAccountService` 로 회원 행을 읽고 쓴다 |
| `membership` | `MembershipServiceImpl`, `ApprovedShopperLookupImpl`, `MembershipState`, `MembershipPhotoCleanupScheduler` | 쇼퍼 회원권 사진 제출·상태 조회(만료 전 갱신 포함), 승인·반려, 승인 취소와 되돌리기, 남은 사진 치우기. 알림이 새 주문을 알릴 쇼퍼 명단은 `ApprovedShopperLookup` 으로 읽는다(`MembershipService` 와 알림이 서로를 생성자로 부르지 않게) |
| `admin` | `AdminController`, `AdminSessionInterceptor`, `AdminAccountInitializer` | 관리자 웹(로그인, 회원권 대기 목록·사진·승인·반려, 승인된 회원권 목록·승인 취소), 서버가 뜰 때 설정으로 관리자 계정 만들기 |
| `store` | `StoreServiceImpl` | 매장 목록 |
| `product` | `ProductServiceImpl`, `domain/ProductSearchRule`, `domain/ProductVisibility`, `domain/ProductPageRule` | 상품 목록(상위 탭·검색어·페이지, 누적 주문 수 순)과 상세(설명·고시·후기·AI 요약 포함). 푸드코트는 뺀다(`ProductVisibility.EXCLUDED_CATEGORIES`). 검색어는 앞뒤 공백을 뗀 뒤 50자까지 받고 `%`·`_` 도 글자 그대로 찾는다(넘으면 `INVALID_INPUT`, `category` 는 30자까지). 장바구니·찜·후기·카탈로그는 `ProductService` 로 보이는 상품인지 확인한다 |
| `catalog` | `CatalogServiceImpl` | A01 용 전체 카탈로그 스냅샷. 버전마다 한 번만 만들어 메모리에 두고, 요청마다 DB 에서 버전만 읽어 같으면 둔 것을 준다. 앱 버전이 최신이면 304. 매일 04:00 인기도가 바뀌었으면 버전을 올린다 |
| `review` | `ReviewServiceImpl`, `ReviewSummaryServiceImpl`, `ReviewSummaryGenerator`, `ReviewSummaryCallGuard`, `ChatCompletionsReviewSummaryClient` | 후기 쓰기·한 건 읽기·고치기·지우기와 쓰기·고치기 기한, A02 요약과 AI 호출 상한. 규칙은 `domain/` 의 `ReviewWindow`·`ReviewContent`·`ReviewSummaryRule`·`SummaryCircuitBreaker` |
| `review.report` | `ReviewReportServiceImpl`, `ReviewReportReason`, `ReviewRemovalNotice` | 후기 신고(`POST /api/reviews/{reviewId}/reports`), 관리자 웹의 신고된 후기 목록·삭제·기각. 화면은 `admin` 의 `AdminReviewController` 가 그린다(10장) |
| `order` | `OrderServiceImpl`, `OrderPlacer`, `domain` 아래 규칙 클래스 | 고객 견적·주문·목록·상세·취소, 배송 시간, 상태 전이·금액·환불·배달 거리 규칙. 상태별 고객 알림 문구는 `domain/OrderStatusNotice` 가 고른다. `OrderPlacer` 는 일반 주문과 소분 주문이 같이 쓰는 금액 계산과 주문 저장이다. `domain/DeliveryProgress` 는 배송 중인 쇼퍼가 매장에서 내 문 앞까지 몇 % 왔는지 계산한다 |
| `splitroom` | `SplitRoomServiceImpl`, `SplitRoomAutoCancelScheduler`, `domain` 아래 규칙 클래스 | 소분 방 만들기·목록·상세·삭제, 참여·수량 수정·나가기, 1분마다 자동 취소 |
| `shopper` | `ShopperOrderServiceImpl`, `ShopperLocationServiceImpl` | 쇼퍼 주문 목록, 수락부터 문 앞 배달 완료까지. 고객 이름은 실명 대신 닉네임, 없으면 가린 실명. 배송 중인 쇼퍼가 보낸 마지막 위치를 서버 메모리에 보관 |
| `stamp` | `StampServiceImpl`, `domain/StampGrade` | 수령 완료 때 Stamp 1개 적립, 등급과 할인율 |
| `notification` | `NotificationServiceImpl`, `fcm/FcmDispatcher`, `fcm/HttpV1FcmSender`, `NotificationCleanupScheduler` | 알림함 저장, 커밋 뒤 FCM 발송(대기열·다시 보내기·죽은 토큰 정리), 오래된 알림 삭제. 주문 상태 이름은 보지 않고, 맡기는 쪽이 고른 제목·본문·받는 사람을 저장·발송한다 |
| `wishlist` | `WishlistServiceImpl` | 고객의 찜하기·찜 풀기·내 찜 목록. 없는 상품과 푸드코트 메뉴는 찜할 수 없고 목록에도 나오지 않는다 |
| `cart` | `CartServiceImpl` | 고객별 장바구니 조회·수량 정하기·빼기(최대 100가지), 주문한 상품 빼기 |
| `address` | `AddressServiceImpl` | 고객별 배송지 목록(최대 10개)과 기본 배송지. 앱 주문서의 "배송지 변경"이 쓴다(수정 API 는 아직 안 씀) |
| `setting` | `SettingServiceImpl`, `SettingKey` | `app_setting` 키-값(수수료율, 배송비, 할증, 카탈로그 버전). 주문·카탈로그는 `SettingService` 로 읽는다 |

### 4.1 패키지 관계도

기능 패키지들이 일하면서 서로 무엇을 주고받는지 그린 그림이다. 화살표는 2026-12-30 에 코드의 import 에서 다시 찾아 아래 표와 대조했고, 각 화살표가 하는 일은 실제로 부르는 코드를 읽고 적었다. 번호는 생긴 순서다(1~31번 12-28, 32~37번 12-29 회원 탈퇴, 38~45번 12-30). 2026-12-31 에 25번(`notification` → `order`)을 끊어 표의 관계는 44개다. 그림(`server-package-deps.svg`)은 2026-12-30 기준이라 25번 선이 남아 있을 수 있다.

![BigCart 서버 패키지 관계도: 기능 패키지 17개와 그 사이에서 주고받는 일 45가지](server-package-deps.svg)

번호나 패키지를 누르면 설명이 나오는 페이지도 있다: [`server-package-deps.html`](server-package-deps.html). 저장소를 받은 뒤 브라우저로 연다(GitHub 화면에서는 소스로 보인다).

**읽는 법**

- **상자**: 한 가지 일을 맡은 패키지
- **`A → B`**: A 가 B 의 도움을 받음. B 를 고치면 A 도 확인
- **파란 선**: 일을 부탁하고 결과만 받음
- **주황 선**: 부탁하지 않고 상대의 DB 테이블을 직접 읽고 씀
- **회색 점선**: 상대가 정한 규칙·상태 이름만 가져다 씀
- **상자 안의 ● ■**: `global` 을 쓴다는 표시. ● 로그인 확인, ■ 오류 응답
- **그림에 없는 것**: SQL 로 다른 패키지의 테이블을 직접 읽는 관계

**그림에서 볼 것**

- **알림은 한 곳에 맡김**: `order`·`shopper`·`splitroom`·`membership`·`review` 5곳이 `notification` 에 알림을 맡김. `auth` 는 탈퇴 때 알림함을 지워 달라고 맡김. 누구에게 무엇을 알릴지는 맡기는 쪽이 정함. 주문 상태 알림도 맡기는 쪽이 `OrderStatusNotice` 로 문구를 고르고, 알림함 저장과 푸시 발송은 `notification` 이 함
- **등급도 같이 씀**: `order`·`splitroom` 은 금액 계산에 쓸 고객 등급을 `stamp` 에 물어봄. `shopper` 는 배달 완료 때 Stamp 적립을 맡김
- **도움을 가장 많이 받는 곳**: `auth` 와 `order` (각 8곳). 회원 탈퇴 하나가 주문·소분 방을 확인하고 배송지·장바구니·찜·알림함을 지움. 주문 하나에 상품·설정값·등급·알림·쇼퍼 위치·후기 기한·장바구니·회원 확인이 필요함. 다음은 `shopper` (6곳)
- **가장 많이 기대는 곳**: `member` (9곳). 회원 테이블은 `auth`·`admin` 이 직접 읽음. 이름 가리는 규칙은 `shopper`·`product`·`order`·`review` 가 빌림. 탈퇴한 회원인지는 `shopper`·`order`·`cart`·`wishlist` 가 확인함. `notification` 은 못 쓰게 된 푸시 토큰을 지워 달라고 맡김. 다음은 `notification` (6곳), `product` (5곳), `order` (4곳)
- **서로 주고받는 쌍 4개**: `membership` ↔ `notification` (4·23). `order` ↔ `shopper` (11·24). `product` ↔ `review` (12·18). `order` ↔ `review` (38·26). `order` 와 `notification` 은 주문·쇼퍼·소분 방이 알림을 맡기는 한 방향만 남았다(5·6·7)
- **점선이지만 일도 맡기는 선 2개**: `shopper → member`(28)와 `order → member`(31)는 이름 가리는 규칙을 빌리는 선이라 회색 점선으로 그렸지만, 저장하기 직전에 탈퇴한 회원인지 확인하는 일도 맡김(`MemberService.requireNotWithdrawn`)
- **표시가 없는 global 기능**: 상자 안의 ● ■ 는 로그인 확인과 오류 응답뿐임. `image`(`membership`·`shopper`·`member` 가 올라온 사진을 다시 만들 때 씀), `validation`(`address`·`order`·`splitroom`·`review` 의 글자 검사), `web`(모든 요청의 본문 상한, `/uploads/**` 와 `admin` 의 응답 헤더)은 표시가 없음
- **주황 선**: 2026-12-31 전에는 Java 코드가 상대 매퍼를 직접 부르던 곳이다. 지금은 그 호출을 서비스 인터페이스로 옮겼다. 그림(`server-package-deps.svg`)은 2026-12-30 기준이라 주황 선이 남아 있을 수 있다. SQL JOIN 으로 다른 패키지 테이블을 읽는 관계는 그림에 없고, 아래 "회원 테이블" 항목을 본다

**코드를 고칠 때 알아 둘 점**

- "푸드코트 메뉴는 뺀다"는 기준은 `ProductVisibility.EXCLUDED_CATEGORIES` 한곳에 있다. 장바구니·찜은 `ProductService.lockVisibleForShare`, 후기 목록은 `ProductService.requireVisible`, 카탈로그는 `ProductService.listVisibleProducts` 를 부른다. 페이지 규칙은 `ProductPageRule` 이다.
- `ReviewMapper.xml` 은 후기 목록을 읽을 때 `ProductMapper` 에 정의된 `reviewMap` 을 쓴다. Java 코드의 import 에는 나타나지 않는다.
- `notification` 은 `order` 패키지를 보지 않는다. 주문 상태가 바뀌면 `order`·`shopper`·`splitroom` 이 `OrderStatusNotice` 로 고객 문구를 고르고, `NotificationService.notify` 에 받는 사람·종류·제목·본문·주문 번호를 넘긴다. 알림함은 같은 트랜잭션에 저장하고, FCM 은 커밋 뒤에 보낸다. `notification` 매퍼는 화면 갱신 신호를 보낼 때 `orders.customer_id` 를 SQL 로 읽는다. Java 의존은 아니다.
- 회원 테이블(`users`)은 `member` 밖의 SQL 도 직접 읽거나 쓴다: `order`·`shopper`·`product`·`review`·`membership`(이름·전화번호 JOIN), `notification`(푸시 토큰), `stamp`(Stamp 개수 읽기·더하기), `address`·`membership`·`review`(회원 행 잠금. `review` 는 신고자의 행을 잠그고 하루 신고 수를 센다). `users` 의 컬럼을 바꾸면 이 매퍼 XML 도 함께 본다.
- 각 화살표의 import 문은 위 페이지에서 번호를 누른 뒤 "코드에서 확인하기"를 펴면 볼 수 있다.

**기능을 부탁한다 (12개)** — 상대에게 일을 맡기고 결과만 받는다. 상대가 그 일을 어떻게 하는지는 몰라도 된다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 1 | `admin` → `membership` | 관리자 웹이 회원권 심사와 승인 취소를 맡긴다 | 관리자가 웹에서 심사 대기 목록이나 승인된 회원권 목록을 열 때, 쇼퍼가 낸 회원권 사진을 볼 때, 승인이나 반려를 누를 때, 승인을 취소하거나 취소를 되돌릴 때. | 어느 신청인지, 누가 처리하는지(관리자), 반려나 승인 취소라면 그 사유, 목록이라면 몇 쪽인지. | 심사를 기다리는 신청 목록(20건씩)과 전체 대기 건수, 지금 유효한 회원권 목록(20건씩, 탈퇴한 회원은 뺀다), 회원권 사진, 처리가 됐는지 여부. 다른 관리자가 먼저 처리했으면 "이미 처리됨"으로 답한다. |
| 2 | `auth` → `membership` | 로그인하는 쇼퍼가 승인된 쇼퍼인지 물어보고, 탈퇴하는 회원의 심사 대기 건을 닫아 달라고 맡긴다 | 쇼퍼가 로그인할 때(고객이 로그인할 때는 묻지 않는다). 회원이 탈퇴할 때. | 로그인한 회원이 누구인지. 탈퇴하는 회원이 누구인지. | 지금 유효한 회원권 승인이 있는지(예 또는 아니오). 탈퇴 때는 심사 대기 중인 건을 반려(사유 "회원 탈퇴")로 닫고 탈퇴가 확정된 뒤에 그 사진을 지운다. 알림은 보내지 않는다. |
| 3 | `shopper` → `membership` | 새 주문을 보여 주거나 맡기기 전에 승인된 쇼퍼인지 확인한다 | 쇼퍼가 새 주문 목록을 볼 때, 아직 아무도 맡지 않은 주문을 열어 볼 때, 주문을 수락할 때. | 쇼퍼가 누구인지. | 예 또는 아니오. 아니오면 "회원권 승인이 필요하다"는 오류로 거절한다. |
| 4 | `membership` → `notification` | 회원권 심사 결과와 승인 취소를 쇼퍼에게 알려 달라고 맡긴다 | 관리자가 회원권을 승인하거나 반려했을 때(만료 전 갱신 포함), 승인을 취소하거나 취소를 되돌렸을 때. | 알릴 쇼퍼, 제목("회원권 인증이 승인됐어요" 또는 "반려됐어요", 갱신이면 "회원권 갱신이 승인됐어요" 또는 "반려됐어요", "회원권 승인이 취소될 예정이에요", "회원권 승인 취소가 철회됐어요"), 본문(반려면 사유와 "사진을 다시 제출해 주세요", 승인 취소면 사유와 언제부터 새 주문을 받을 수 없는지). | 돌려받는 것은 없다. `notification` 이 알림함에 저장하고, 처리가 확정된 뒤에 푸시를 보낸다. |
| 5 | `order` → `notification` | 주문이 접수되거나 취소되면 고객과 쇼퍼들에게 알려 달라고 맡긴다 | 고객이 주문했을 때, 고객이 주문을 취소했을 때. | 고객, 알림 종류(`STATUS_CHANGED`), `OrderStatusNotice` 가 고른 제목·본문, 주문 번호. 새 주문이면 매장 이름과 상품 수도 건넨다. | 돌려받는 것은 없다. 고객 알림함에 "주문이 접수됐어요"나 "주문이 취소됐어요"가 쌓이고 커밋 뒤 푸시가 나간다. 승인된 쇼퍼 모두에게 "새 주문이 들어왔어요"를 보낸다. 취소된 주문은 쇼퍼 화면의 새 주문 목록에서 빠지게 신호를 보낸다. |
| 6 | `shopper` → `notification` | 쇼퍼가 한 단계 진행할 때마다 고객에게 알려 달라고 맡긴다 | 주문 수락, 매장 도착, 상품 담기, 품절 처리, 결제, 배송 출발, 문 앞 배달 완료. | 고객, 알림 종류, `OrderStatusNotice` 가 고른 제목·본문, 주문 번호. 품절이면 어떤 상품이 품절됐고 얼마를 환불하는지도 건넨다. | 돌려받는 것은 없다. 고객은 단계마다 알림을 받는다("쇼퍼가 배정됐어요"부터 "배달이 완료됐어요"까지). 상품을 하나 담을 때는 알림함이 쌓이지 않게 화면만 새로 고친다. 모든 상품이 품절이면 "주문이 취소됐어요 · 전액 환불"을 보낸다. |
| 7 | `splitroom` → `notification` | 소분 방이 바뀌면 그 방에 있는 고객의 화면을 새로 고치게 하고, 방이 차거나 취소되면 알려 달라고 맡긴다 | 누가 참여하거나 수량을 바꾸거나 나갈 때, 수량이 다 모였을 때, 자동 취소될 때. 방을 만들거나 지울 때는 맡기지 않는다(그 방에 다른 고객이 없다). | 어느 방인지, 그 방의 누구에게 신호를 보낼지(방장과 참여자 가운데 바꾼 본인과 같은 일로 알림을 받는 사람을 뺀 고객), 누구에게 무슨 말을 알릴지. 방에서 나가 주문이 취소되면 고객·종류·`OrderStatusNotice` 의 취소 문구·주문 번호. | 돌려받는 것은 없다. 신호를 받은 고객 화면의 방 목록이 새로 고쳐진다(알림은 뜨지 않는다). 방에 없는 고객은 앱의 10초 갱신으로 본다. 수량이 다 모이면 참여자에게 "소분 방이 다 찼어요"를, 쇼퍼들에게 새 주문 알림을 보낸다. 나가서 취소된 주문은 "주문이 취소됐어요"를 보낸다. |
| 8 | `order` → `stamp` | 금액을 계산하기 전에 고객의 등급을 물어본다 | 고객이 주문서에서 예상 금액을 볼 때, 주문할 때. | 고객이 누구인지. | 고객의 지금 등급. 등급마다 대행 수수료 할인율이 정해져 있다(WELCOME 0%, SILVER 10%, GOLD 20%, VIP 30%). |
| 9 | `shopper` → `stamp` | 배달이 끝나면 고객에게 Stamp 를 하나 쌓아 달라고 맡긴다 | 쇼퍼가 문 앞 사진을 올려 배달을 완료했을 때. | 어느 고객의 어느 주문인지. | 돌려받는 것은 없다. 고객의 Stamp 가 하나 늘고, 개수에 따라 등급이 올라간다. |
| 10 | `splitroom` → `stamp` | 소분 주문의 예상 금액을 낼 때 고객의 등급을 물어본다 | 고객이 아직 참여하지 않은 방의 예상 금액을 볼 때. | 고객이 누구인지. | 고객의 지금 등급(수수료 할인율). |
| 11 | `order` → `shopper` | 고객에게 "쇼퍼가 어디쯤 왔는지" 보여 주려고 쇼퍼의 마지막 위치를 물어본다 | 고객이 배송 중인 주문의 상세 화면을 볼 때. | 그 주문을 맡은 쇼퍼가 누구인지. | 쇼퍼 앱이 마지막으로 보낸 위치와 그 뒤로 지난 시간. 받은 위치가 없으면 "없음"으로 답한다. |
| 12 | `product` → `review` | 상품 상세 화면에 넣을 AI 후기 요약을 달라고 한다 | 고객이 상품 상세 화면을 열 때. | 어느 상품인지. | 미리 만들어 둔 후기 요약(제품 특징, 추천 대상). 후기가 5개 미만이거나 요약이 아직 없으면 "없음"이고, 앱은 요약 카드를 숨긴다. |

**회원 탈퇴가 부탁한다 (6개, 2026-12-29 추가)** — `auth` 의 탈퇴(`WithdrawalServiceImpl`)가 각 기능의 서비스 인터페이스에 맡긴다. 회원권 심사 닫기는 2번, 회원 행과 프로필 사진은 14번이다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 32 | `auth` → `order` | 탈퇴해도 되는지, 끝나지 않은 주문이 있는지 물어본다 | 회원이 탈퇴할 때. 회원 행을 잠그기 전에 한 번, 잠근 뒤에 한 번 더 묻는다. | 탈퇴하는 회원이 누구인지. | 끝나지 않은 주문이 있는지(고객으로 한 주문과 소분 주문, 쇼퍼로 맡은 주문). 있으면 탈퇴를 `WITHDRAWAL_BLOCKED` 로 거절한다. |
| 33 | `auth` → `splitroom` | 방장으로 모집 중인 소분 방이 있는지 물어본다 | 32번과 같은 때. | 탈퇴하는 회원이 누구인지. | 모집 중인 방이 있는지. 있으면 탈퇴를 `WITHDRAWAL_BLOCKED` 로 거절한다. |
| 34 | `auth` → `address` | 탈퇴하는 회원의 배송지를 지워 달라고 맡긴다 | 탈퇴를 저장할 때(32·33번을 통과한 뒤, 같은 트랜잭션). | 탈퇴하는 회원이 누구인지. | 돌려받는 것은 없다. 주문에 복사된 배송 주소는 주문 기록으로 남는다. |
| 35 | `auth` → `cart` | 탈퇴하는 회원의 장바구니를 지워 달라고 맡긴다 | 34번과 같은 때. | 탈퇴하는 회원이 누구인지. | 돌려받는 것은 없다. |
| 36 | `auth` → `wishlist` | 탈퇴하는 회원의 찜을 지워 달라고 맡긴다 | 34번과 같은 때. | 탈퇴하는 회원이 누구인지. | 돌려받는 것은 없다. |
| 37 | `auth` → `notification` | 탈퇴하는 회원의 알림함을 지워 달라고 맡긴다 | 34번과 같은 때. | 탈퇴하는 회원이 누구인지. | 돌려받는 것은 없다. 푸시 주소는 회원 행을 비울 때 같이 지워진다(14번). |

**주문이 후기에 부탁한다 (1개, 2026-12-30 추가)** — 후기를 언제까지 쓸 수 있는지는 `review` 가 정하고, 주문 상세는 그 답을 품목에 실어 보낸다. 이 방향이 생겨 `order` ↔ `review` 도 서로 주고받는 쌍이 됐다(38·26).

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 38 | `order` → `review` | 받은 품목에 후기를 언제까지 쓸 수 있는지 물어본다 | 고객이 수령 완료한 주문의 상세를 볼 때. | 배달을 완료한 시각(완료 시각이 없는 옛 주문은 주문한 시각). | 후기를 쓸 수 있는 마지막 날과 지금 기한 안인지. 주문 상세는 이 값을 받은 품목마다 `reviewableUntil`·`reviewable` 로 싣는다(이미 후기를 쓴 품목은 `reviewable` 이 false 다). |

**후기 신고가 부탁한다 (2개, 2026-12-30 추가)** — 관리자 웹은 신고된 후기를 `review` 의 `ReviewReportService` 에 맡기고, `review` 는 지운 사실을 `notification` 에 맡긴다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 39 | `admin` → `review` | 관리자 웹이 신고된 후기의 목록과 삭제·기각을 맡긴다 | 관리자가 "신고된 후기" 화면을 열 때, 후기를 지우거나 신고를 기각할 때. | 몇 쪽인지. 지우거나 기각할 때는 어느 후기인지, 누가 처리하는지(관리자), 지울 때는 삭제 사유. | 처리되지 않은 신고가 있는 후기 목록(20건씩: 신고 수, 사유별 수, 최근 설명, 글, 작성자 표시 이름, 상품)과 전체 건수. 지우기는 `review` 가 상품의 평점·후기 수를 다시 계산하고 기록(`review_removal`)과 알림까지 끝낸다. 이미 지워진 후기면 "후기를 찾을 수 없어요". |
| 40 | `review` → `notification` | 관리자가 후기를 지우면 작성자에게 알려 달라고 맡긴다 | 관리자가 신고된 후기를 지웠을 때. 작성자가 탈퇴한 회원이면 맡기지 않는다. | 알릴 회원(작성자), 제목("작성하신 후기가 삭제됐어요"), 본문(상품 이름과 삭제 사유). | 돌려받는 것은 없다. 알림함에 저장되고 커밋 뒤에 푸시가 나간다(알림 종류 `REVIEW_REMOVED`, 주문 번호 없음). |

**장바구니·찜이 더한 것 (3개, 2026-12-30 추가)** — 셋 다 상대의 서비스 인터페이스에 맡긴다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 41 | `order` → `cart` | 주문한 상품을 그 고객의 장바구니에서 빼 달라고 맡긴다 | 고객이 일반 주문을 해서 주문이 저장됐을 때(같은 트랜잭션). 소분 구매 주문과, 같은 `clientOrderKey` 로 다시 온 요청은 맡기지 않는다. | 고객이 누구인지, 주문한 상품 번호들. | 돌려받는 것은 없다(`CartService.removeOrdered`). 장바구니에 없는 상품은 그냥 지나간다. 한 번에 주문할 수 있는 가짓수(100)도 `cart` 가 정한 값(`CartService.MAX_KINDS`)을 쓴다. |
| 42 | `cart` → `member` | 장바구니에 담는 고객이 탈퇴한 회원이 아닌지 확인한다 | 고객이 상품을 담거나 수량을 바꿀 때, 저장하기 직전. | 고객이 누구인지. | 탈퇴했으면 401 로 거절한다(`MemberService.requireNotWithdrawn`). 회원 행을 공유 잠금으로 읽으므로, 탈퇴가 먼저 끝났으면 거절되고 담기가 먼저면 탈퇴가 그 행까지 지운다. |
| 43 | `wishlist` → `member` | 찜하는 고객이 탈퇴한 회원이 아닌지 확인한다 | 고객이 상품을 찜할 때, 저장하기 직전. | 고객이 누구인지. | 42번과 같다. |

**알림이 부탁한다 (1개, 2026-12-30 추가)**

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 44 | `notification` → `member` | 더는 쓸 수 없는 푸시 토큰을 지워 달라고 맡긴다 | FCM 이 그 토큰은 등록이 풀렸다거나 토큰이 아니라고 답했을 때(8장). | 어느 회원인지와 보낼 때 쓴 토큰. | 돌려받는 것은 없다. 회원의 토큰이 지금도 그 값일 때만 지운다(그사이 새 토큰을 등록했으면 그대로 둔다). |

**후기 신고가 규칙을 빌린다 (1개, 2026-12-30 추가)**

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 45 | `review` → `member` | 관리자 웹의 신고된 후기 목록에 작성자 이름을 가려서 보여 준다 | 관리자가 "신고된 후기" 화면을 열 때. | 작성자의 닉네임과 실명. | 보여 줘도 되는 이름(`NameMasker.displayName`). 쇼퍼에게 고객 이름을 보여 줄 때(28번)와 같은 규칙이다. |

**상대 창구로 부탁한다 (11개, 2026-12-31 에 매퍼 직접 호출을 옮김)** — 전에는 상대 매퍼를 직접 불렀고, 지금은 그 기능의 서비스 인터페이스를 부른다. SQL JOIN 은 각 기능 매퍼에 남아 있다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 13 | `admin` → `member` | 관리자 로그인에서 회원 정보를 `MemberAccountService` 로 찾는다 | 관리자가 관리자 웹에 로그인할 때. | 입력한 이메일. | 그 이메일의 회원 정보. `admin` 이 비밀번호가 맞는지와 관리자 역할인지를 확인한다. |
| 14 | `auth` → `member` | 가입, 로그인, 계정 찾기에서 `MemberAccountService` 로 회원 정보를 읽고 쓴다 | 회원 가입, 이메일·닉네임 중복 확인, 로그인, 로그아웃, 이메일 찾기, 비밀번호 재설정, 회원 탈퇴. | 이메일, 닉네임, 이름과 전화번호, 새 비밀번호 같은 입력값. | 가입 때는 같은 이메일·닉네임이 이미 있는지 확인한 뒤 새 회원을 저장한다. 로그인 때는 이메일로 회원을 찾아 비밀번호를 확인한다. 로그아웃 때는 그 회원의 푸시 주소를 지워 알림이 더 가지 않게 한다. 이메일 찾기는 이름과 전화번호로 회원을 찾고, 비밀번호 재설정은 새 비밀번호를 저장한다. 회원 탈퇴는 회원 행을 잠그고 개인정보를 비운 뒤 프로필 사진 파일을 지워 달라고 맡긴다(`ProfileImageStorage`). 가입 때 이름 형식은 `member` 의 규칙(`MemberName`)으로 검사한다. |
| 15 | `cart` → `product` | 장바구니에 담기 전에 그 상품이 실제로 있는지 `ProductService.lockVisibleForShare` 로 확인한다 | 고객이 상품을 장바구니에 담거나 수량을 바꿀 때. | 상품 번호. | 상품이 있는지. 없는 상품이거나 푸드코트 메뉴면 "상품을 찾을 수 없어요"로 거절한다. 확인하면서 상품 행을 공유 잠금으로 읽어 잠그는 순서를 주문 저장과 같게 한다(12장). |
| 16 | `catalog` → `product` | AI 장보기가 쓸 전체 상품 목록을 `ProductService.listVisibleProducts` 로 가져온다 | 앱이 AI 장보기용 상품 목록(카탈로그)을 받아 갈 때. | 건네는 것은 없다. 전체 상품을 달라고 한다. | 푸드코트를 뺀 모든 상품의 정보. `catalog` 가 이것을 AI 장보기가 쓰기 좋은 모양으로 바꿔 앱에 내려 준다. |
| 17 | `wishlist` → `product` | 찜하기 전에 상품이 있는지 `ProductService.lockVisibleForShare` 로 확인하고, 찜 목록을 상품 목록과 같은 모양으로 돌려준다 | 고객이 상품을 찜할 때, 내 찜 목록을 볼 때. | 상품 번호. | 찜할 때는 상품이 있는지 확인한다(없거나 푸드코트 메뉴면 거절). 확인하면서 상품 행을 공유 잠금으로 읽는다(15번과 같다). 찜 목록은 상품 목록 화면과 똑같은 항목(이름, 가격, 사진 등)으로 돌려준다. 목록에서 푸드코트를 빼는 기준은 `ProductVisibility` 다. |
| 18 | `review` → `product` | 후기 목록을 보여 줄 때 상품이 있는지 `ProductService.requireVisible` 로 확인하고, 상품 쪽이 정한 모양으로 돌려준다 | 고객이 상품의 후기 목록을 볼 때. | 상품 번호와 몇 번째 페이지인지. | 상품이 있는지 확인한다(없거나 푸드코트 메뉴면 "상품을 찾을 수 없어요"). 페이지 규칙은 `ProductPageRule`. 후기 한 건, 페이지 묶음, AI 요약의 응답 모양은 `product` 가 정해 둔 것을 쓴다. |
| 19 | `catalog` → `setting` | 상품 목록(카탈로그)의 버전 번호를 `SettingService` 로 읽고 올린다 | 앱이 카탈로그를 요청할 때, 그리고 매일 새벽 4시. | 건네는 것은 없다. | 지금 버전 번호. 새벽 4시에는 그동안 수령 완료된 주문이 있었으면 버전을 하나 올린다. |
| 20 | `order` → `setting` | 금액 계산에 쓰는 요금 설정을 `SettingService` 로 읽는다 | 예상 금액을 낼 때, 주문할 때. | 건네는 것은 없다. | 대행 수수료율, 배송비, 할증 배송비, 할증을 적용하는지. |
| 21 | `splitroom` → `order` | 소분 주문도 일반 주문과 똑같은 방법으로 금액을 계산하고 저장한다. 품목 잠금·저장·상태 이력은 `OrderPlacer` 가 맡는다 | 방을 만들 때, 방에 참여할 때, 예상 금액을 볼 때, 수량을 바꿀 때, 나가거나 방이 취소될 때. | 어느 매장인지, 고른 상품과 수량, 배송지, 고객 등급. | 매장 정보, 배송지가 배달 가능한 거리인지, 금액(상품 금액·수수료·배송비·결제 예정 금액), 저장한 주문의 번호. |
| 22 | `shopper` → `splitroom` | 소분 주문을 처리할 때 `SplitRoomService` 로 방을 먼저 잠그고, 주문이 모두 취소되면 방도 닫는다 | 쇼퍼가 소분 주문을 수락하거나 진행할 때, 품절로 주문이 취소될 때. | 어느 방인지. | 쇼퍼의 동작이 끝날 때까지 그 방을 다른 변경으로부터 잠근다. 방의 주문이 품절로 모두 취소되면 방 상태를 "취소"로 바꾼다. |
| 23 | `notification` → `membership` | 새 주문을 알릴 쇼퍼 명단을 `ApprovedShopperLookup` 으로 읽는다 | 새 주문이 들어왔을 때, 주문이 수락되거나 취소돼 새 주문 목록이 바뀔 때. | 건네는 것은 없다. | 회원권 승인이 유효한 쇼퍼들의 푸시 주소 목록. 이 쇼퍼들에게만 알림을 보낸다. |

**규칙·용어만 빌린다 (7개)** — 상대가 정해 둔 계산 규칙, 상태 이름, 응답 모양을 가져다 쓴다. 상대에게 일을 시키지는 않는다. 25번(`notification` → `order`)은 2026-12-31 에 끊었다.

| 번호 | 관계 | 무슨 일인가 | 언제 | 건네는 것 | 받는 것 |
|---|---|---|---|---|---|
| 24 | `shopper` → `order` | 쇼퍼의 모든 동작을 주문 쪽이 정해 둔 규칙으로 판정한다 | 수락, 매장 도착, 상품 담기와 품절 처리, 결제, 배송 출발, 배달 완료. | 지금 주문 상태와 품목 상태, 결제 예정 금액, 쇼퍼와 매장의 위치. | 다음 단계로 넘어가도 되는지(접수 → 배정 → 장보기 → 결제 → 배송 → 완료 순서만 허용), 품절 때문에 얼마를 환불하고 최종 결제 금액이 얼마인지, 모든 상품이 품절이라 주문을 취소해야 하는지, 쇼퍼가 매장 반경 안에 있는지 판단할 거리. 고객에게 보낼 상태 알림 문구도 `OrderStatusNotice` 에서 가져온다. |
| 26 | `review` → `order` | 후기를 쓸 수 있는 품목인지 주문 상태로 판단한다 | 고객이 후기를 쓸 때. | 후기를 쓰려는 주문 품목. | 쓸 수 있는지 여부. 주문이 "수령 완료"이고 그 품목을 실제로 받았을 때만 쓸 수 있다. |
| 27 | `order` → `product` | 주문할 상품의 이름과 가격을 상품 정보에서 가져온다 | 예상 금액을 낼 때, 주문할 때. | 고객이 고른 상품 번호들. | 각 상품의 이름과 가격. 앱이 보낸 이름과 가격은 쓰지 않는다. 없는 상품이나 푸드코트 메뉴가 하나라도 있으면 "주문할 수 없는 상품이 있어요"로 거절한다. |
| 28 | `shopper` → `member` | 쇼퍼에게 고객 이름을 보여 줄 때 실명을 가린다 | 쇼퍼가 주문 목록이나 주문 상세를 볼 때. | 고객의 닉네임과 실명. | 보여 줘도 되는 이름. 닉네임이 있으면 닉네임, 없으면 실명을 첫 글자만 남기고 가린다("정하늘"은 "정○○"). 2026-12-29 부터는 일도 맡긴다: 주문을 수락해 저장하기 직전에 그 쇼퍼가 탈퇴한 회원이 아닌지 확인한다(`MemberService.requireNotWithdrawn`). |
| 29 | `product` → `member` | 상품 후기의 작성자 이름을 가린다 | 상품 상세나 후기 목록에 후기를 보여 줄 때. | 작성자의 닉네임과 실명. | 보여 줘도 되는 이름. 쇼퍼에게 고객 이름을 보여 줄 때(28번)와 같은 규칙이다. |
| 30 | `member` → `stamp` | "내 정보"에 등급을 넣으려고 Stamp 개수를 등급으로 바꾼다 | 고객이 마이 화면에서 내 정보를 볼 때. | 지금까지 모은 Stamp 개수. | 등급 이름, 수수료 할인율, 다음 등급까지 남은 Stamp 개수. |
| 31 | `order` → `member` | 주문 상세에 담당 쇼퍼 이름을 보여 줄 때 실명을 가린다 | 고객이 주문 상세를 볼 때. 쇼퍼가 아직 배정되지 않았으면 이름이 없다. | 담당 쇼퍼의 닉네임과 실명. | 보여 줘도 되는 이름. 쇼퍼에게 고객 이름을 보여 줄 때(28번)와 같은 규칙이다. 2026-12-29 부터는 일도 맡긴다: 주문과 소분 방을 저장하기 직전에 그 고객이 탈퇴한 회원이 아닌지 확인한다(`OrderPlacer` 가 `MemberService.requireNotWithdrawn` 을 부른다). |

---

## 5. 요청 처리: 인증과 오류

```mermaid
flowchart LR
    App[앱] -->|HTTPS| Caddy
    Caddy -->|HTTP 8080| MVC[Spring MVC]
    MVC --> R["LoginUserArgumentResolver<br/>(AuthUser 를 받는 API)"]
    R --> C["Controller<br/>@Valid 요청 검사"]
    C --> S["Service @Transactional<br/>역할 검사 · 규칙 · 상태 전이"]
    S --> M[Mapper XML]
    M --> DB[(MySQL)]
    S -.->|커밋 뒤| F[FCM 발송 스레드]
    S -.->|BusinessException| H[GlobalExceptionHandler]
    H -.->|"code · message JSON"| App
```

### 5.1 인증

- `@LoginUser AuthUser user` 파라미터가 있는 API 만 로그인이 필요하다(57개). 매장·상품·카탈로그·후기 목록과 로그인 전 인증 API 는 열려 있다. 해석기는 애너테이션이 아니라 `AuthUser` 타입을 보고 채운다. `@LoginUser` 를 빠뜨려도 Spring 이 요청 파라미터(`?id=1&role=ADMIN`)로 `AuthUser` 를 만들어 주는 일이 없다.
- `LoginUserArgumentResolver` 순서
  1. `Authorization: Bearer {JWT}` 가 있으면 서명과 만료를 검사하고 `sub`(사용자 id), `role`, `ver`(토큰 버전)를 꺼낸다. `ver` 가 그 회원의 `users.token_version` 과 다르거나 회원이 없거나 탈퇴했으면(`users.withdrawn_at`) 401 이다(요청마다 회원 한 줄을 읽는다).
  2. 토큰이 없고 `bigcart.auth.dev-header-enabled=true` 면 `X-User-Id`·`X-User-Role` 헤더를 읽는다. 이 설정이 켜져 있으면 서버가 뜰 때 경고 로그를 남긴다.
  3. 둘 다 아니면 401 `UNAUTHORIZED`.
- 역할은 서비스가 `user.requireRole(Role.CUSTOMER)` 처럼 직접 검사한다(다르면 403 `FORBIDDEN`). 쇼퍼의 주문 목록·수락은 회원권 승인(`MembershipService.isApproved`)도 본다.
- JWT 는 서버에 저장하지 않는다(7일). 대신 발급할 때 `users.token_version` 을 토큰의 `ver` 에 넣고, 비밀번호를 재설정할 때 이 값을 1 올린다. 그러면 그전에 발급한 토큰은 모든 기기에서 401 이 된다. `ver` 가 없는 옛 토큰은 버전 0 으로 읽는다.
- 로그인 시도 제한(`LoginAttemptLimiter`): 회원 id 와 접속 주소(IP) 한 쌍마다 10분에 5번까지만 비밀번호를 확인한다. 넘으면 429 `TOO_MANY_REQUESTS` 이고, 로그인에 성공하면 횟수를 지운다. 앱 로그인과 관리자 웹 로그인이 같이 쓰고 횟수는 서버 메모리에 둔다. 접속 주소는 `request.getRemoteAddr()` 이다. 운영에서는 Caddy 가 넣은 `X-Forwarded-For` 의 주소가 된다(15장).
- 아이디 찾기 제한(`FindEmailAttemptLimiter`): 접속 주소(IP)마다 10분에 5번까지만 찾는다. 찾았든 못 찾았든 세고(이름·전화번호를 바꿔 가며 가입 여부를 알아보지 못하게), 형식 오류로 거절된 요청은 세지 않는다. 넘으면 429 `TOO_MANY_REQUESTS`. 횟수는 서버 메모리에 둔다.
- 회원 탈퇴(`POST /api/auth/withdraw`, `WithdrawalServiceImpl`)
  - 비밀번호를 다시 확인한다. 로그인 시도 제한(`LoginAttemptLimiter`)과 횟수를 같이 센다. 틀리면 400 `INVALID_PASSWORD` 다(401 이면 앱이 세션이 끝난 것으로 본다). 비밀번호 확인(BCrypt)은 DB 트랜잭션 밖에서 한다.
  - 끝나지 않은 주문(고객의 주문·소분 주문, 쇼퍼가 맡은 주문. `OrderService.hasUnfinishedOrders`)이나 방장으로 모집 중인 소분 방(`SplitRoomService.hasOpenRoomAsHost`)이 있으면 409 `WITHDRAWAL_BLOCKED`. 관리자 계정은 403 `FORBIDDEN`.
  - 지우는 일은 `READ_COMMITTED` 트랜잭션 하나다. 회원 행을 `FOR UPDATE` 로 잠근 뒤 위 확인을 다시 하고(잠금을 기다리는 동안 들어온 주문을 본다), 배송지·장바구니·찜·알림을 지우고(각 기능의 `deleteAllOnWithdrawal`), 회원 행의 개인정보를 비운다: 이메일은 `withdrawn-회원번호`(같은 이메일로 다시 가입할 수 있다), 이름은 "탈퇴한 회원", 휴대폰 번호는 빈 값, 비밀번호 해시는 맞을 수 없는 값, 닉네임·프로필 사진(파일은 커밋 뒤 삭제)·FCM 토큰은 NULL, `token_version` + 1, `withdrawn_at` = 지금.
  - 주문·후기·Stamp 이력은 `users` 를 참조하므로 회원 행은 지우지 않는다. 주문 기록(주문에 복사된 주소 포함)과 후기는 남고 이름 자리에 "탈퇴한 회원"이 나간다(`NameMasker.displayName`). `TODO:` 주문 기록의 보관 기간은 정해지지 않았다.
  - 탈퇴한 회원은 로그인·아이디 찾기·비밀번호 재설정에서 없는 계정과 같다(`MemberMapper` 의 조회가 `withdrawn_at IS NULL` 을 건다). "탈퇴한 회원"은 가입·내 정보 수정의 이름으로 쓸 수 없다(`MemberName`).
  - 로그인 확인을 지난 직후에 탈퇴한 회원의 요청이 주문·소분 방·배송지를 새로 만들지 못하게, 주문 저장(`OrderPlacer`)·방 만들기·주문 수락·배송지 추가·장바구니 담기·찜하기는 저장하기 전에 회원 행을 잠그며 탈퇴 여부를 다시 본다(`MemberService.requireNotWithdrawn`, 탈퇴했으면 401).
- 로그아웃은 본문의 `fcmToken` 이 `users.fcm_token` 과 같을 때만 그 토큰을 지운다. 같은 계정으로 나중에 로그인한 다른 기기의 푸시는 끊기지 않는다. 본문은 있는데 `fcmToken` 이 없으면(푸시 토큰이 없는 기기) 아무것도 지우지 않고, 본문을 보내지 않는 옛 앱은 전처럼 그냥 지운다.
- 로그인 응답은 `accessToken`, `role`, `approved`. 승인 전 쇼퍼도 로그인은 되고, 앱이 `approved=false` 를 보고 "인증 대기 중" 화면을 띄운다.
- 관리자 웹은 JWT 가 아니라 서버 세션을 쓴다(10장).

### 5.2 오류 응답

| 경우 | HTTP | code |
|---|---|---|
| 서비스가 던진 `BusinessException` | `ErrorCode` 에 정한 상태 | 그 코드 |
| `@Valid` 검사 실패, 요청 파라미터의 제약(`@Email` 등) 위반 | 400 | `INVALID_INPUT` (메시지에 필드·파라미터 이름) |
| 본문 JSON 이 깨짐, Content-Type 이 다름, 필수 파라미터·헤더·파트 없음, 타입 불일치, multipart 본문을 읽지 못함 | 400 | `INVALID_INPUT` |
| `Accept` 헤더가 JSON 을 받지 않음 | 406 | `INVALID_INPUT` |
| 업로드 크기 초과 | 400 | `INVALID_INPUT` |
| 사진 올리기가 아닌 요청의 본문이 64KB 를 넘음 | 400 | `INVALID_INPUT` ("요청이 너무 커요.") |
| 주소나 헤더가 8KB(Tomcat 기본값)를 넘음, 요청 줄에 쓸 수 없는 글자가 있음 | 400 | `INVALID_INPUT` |
| 없는 경로 | 404 | `NOT_FOUND` |
| 지원하지 않는 메서드 | 405 | `NOT_FOUND` |
| 그 밖의 예외 | 500 | `INTERNAL_ERROR` (내용은 로그에만 남긴다) |

오류 본문은 요청의 `Accept` 헤더와 상관없이 항상 JSON 이다(`Accept: text/html` 로 불러도 401·404·500 이 같은 모양으로 나간다).

주소·헤더가 너무 크거나 요청 줄이 깨진 요청은 Tomcat 이 Spring 에 넘기지 않고 직접 400 으로 답한다. 필터도 `GlobalExceptionHandler` 도 거치지 않아서, Tomcat 이 오류 본문을 쓰는 자리(Host 의 `ErrorReportValve`)를 `JsonErrorReportValve` 로 바꿔 같은 `{code, message}` 를 쓰게 했다(`TomcatErrorReportConfig`). 전에는 Tomcat 의 HTML 오류 페이지가 나갔다. 상태 코드는 Tomcat 이 정한 값 그대로이고, 코드는 상태에 맞는 공통 코드다(401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `NOT_FOUND`, 그 밖의 4xx `INVALID_INPUT`, 5xx `INTERNAL_ERROR`). 컨트롤러나 오류 페이지가 이미 본문을 쓴 응답은 건드리지 않는다.

오류 코드 전체(41개)와 HTTP 상태는 `docs/BigCart 개발 명세서.md` 9장의 오류 코드 표에 있다.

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
- 한 번에 품목 100가지(`CartService.MAX_KINDS`), 상품 금액 1,000만 원(`PriceCalculator.MAX_ITEM_AMOUNT`)까지 받는다. 넘으면 견적·주문 모두 `ORDER_ITEM_LIMIT_EXCEEDED`·`ORDER_AMOUNT_LIMIT_EXCEEDED`(둘 다 400)이고, `message` 에 한도 숫자를 넣어 준다. 앱은 이 두 코드와 `CART_FULL` 일 때만 서버 문구를 그대로 보여 준다(앱에 한도 숫자를 따로 두지 않으려는 것이다). 400 으로 둔 것은 옛 앱이 모르는 코드를 HTTP 상태로 풀이하기 때문이다(400 은 입력 오류로 본다). 금액 상한은 소분 구매의 금액 계산도 같은 `PriceCalculator` 를 쓰므로 같은 코드가 나간다.
- 일반 주문이 저장되면 같은 트랜잭션에서 주문한 상품을 그 고객의 장바구니에서 뺀다(`OrderServiceImpl.createOrder` 가 `CartService.removeOrdered` 를 부른다). 담긴 수량과 주문 수량이 달라도 뺀다. 주문이 거절되면 장바구니는 그대로다. 소분 구매 주문(`SplitRoomServiceImpl` 이 `OrderPlacer` 를 바로 부른다)과 같은 `clientOrderKey` 로 다시 온 요청은 빼지 않는다.
- 고객이 본 금액 확인: 주문 요청에 `expectedAmount`(견적의 `totalAmount`)가 있으면 `OrderPlacer.place` 가 계산한 승인 금액과 비교하고, 다르면 저장하지 않고 `ORDER_AMOUNT_CHANGED`(409)다. 견적과 주문 사이에 상품 가격, `app_setting`, 등급이 바뀐 경우다. 없으면 비교하지 않는다(옛 앱). 소분 참여(`POST /api/split-rooms/{roomId}/orders`)도 `expectedAmount` 를 받아 `NewOrderDto` 로 넘기므로 같은 비교를 한다. 소분 수량 수정은 주문에 저장된 비율과 배달비로 다시 계산해서 수량이 같으면 금액 확인과 금액이 같으므로 비교하지 않는다.
- 같은 주문 다시 보내기: 주문 요청의 `clientOrderKey`(64자 이하)를 `orders.client_order_key` 에 남기고 `(customer_id, client_order_key)` 를 UNIQUE 로 둔다. 같은 고객이 같은 키로 다시 보내면 다른 검사 없이 처음 만든 주문 번호를 돌려주고 알림도 다시 보내지 않는다. 같은 키의 요청 둘이 동시에 와서 나중 것이 UNIQUE 에 걸리면(`DuplicateKeyException`) 잠금 읽기(`FOR SHARE`)로 먼저 저장된 주문을 찾아 돌려준다. 키가 없으면 매번 새 주문이다.
- 주문 목록(`GET /api/orders`)은 `created_at DESC, id DESC` 로 `size` 건(기본 50, 최대 100)을 준다. `beforeId` 가 있으면 그 주문의 `(created_at, id)` 보다 뒤에 오는 것만 준다. 주문 번호만 비교하지 않는 것은 시드·시연 주문처럼 번호 순서와 주문 시각 순서가 다른 주문이 있어서다. `beforeId` 가 내 주문이 아니면 빈 목록이다.
- 주문 상세의 담당 쇼퍼: `shopperName` 은 `NameMasker.displayName`(닉네임, 없으면 가린 실명)이고, `shopperPhone` 은 `OrderStatus.isShopperWorking()`(`ASSIGNED`~`DELIVERING`)일 때만 준다.
- 고객 취소는 주문 행을 잠그기 전에 잠그지 않는 조회로 주인을 확인한다. 남의 주문 번호로 취소를 불러도 그 주문 행은 잠기지 않고 `NOT_FOUND` 다.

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

등급(`StampGrade`, 수령 완료 주문 1건에 Stamp 1개): WELCOME 0~2개 0% · SILVER 3~9개 10% · GOLD 10~19개 20% · VIP 20개 이상 30%. 할인은 대행 수수료에만 붙는다. 구간과 할인율은 기획 때의 제안값을 그대로 썼다.

### 6.2 소분 구매

묶음 상품을 여러 고객이 낱개로 나눠 산다. 방 하나에 상품을 1~5개 담고, 금액 확인·참여·수량 수정 요청의 품목(`items`)도 그 수(`CreateSplitRoomRequestDto.MAX_PRODUCTS`)까지만 받는다. 규칙 전체는 `docs/BigCart 소분 구매 서버 작업.md` 1장에 있다. 주문 상태는 새로 만들지 않았고, 방 상태(`split_room.status`)만 따로 있다.

```mermaid
stateDiagram-v2
    [*] --> OPEN: 방 만들기
    OPEN --> FULL: 모든 상품에서 주문 수량의 합 = 낱개 수
    OPEN --> CANCELED: 방장이 삭제, 마감(금요일 밤 12시)까지 안 참
    FULL --> CANCELED: 배송일 낮 12시까지 수락 없음, 품절로 모든 주문이 취소됨
    FULL --> [*]: 배송이 끝나도 FULL
```

- **참여**: 방에 주문하면 참여다. 주문은 `orders.split_room_id` 로 방과 이어지고, 품목은 고른 상품마다 한 줄(수량 = 낱개 수, 단가 = `split_room_product` 의 개당 가격)이다. 금액 계산과 저장은 일반 주문과 같은 `OrderPlacer` 가 한다.
- **방 목록**(2026-12-28): `GET /api/split-rooms` 는 모집 중인 방(`OPEN`, 마감 전)을 위에, 다 찬 방(`FULL`, 배송일이 지나지 않음)을 아래에 두고 각각 방 번호가 큰 것부터 준다. 한 번에 다 주지 않고 나눠 준다.
  - 내 방(방장이거나 취소되지 않은 내 주문이 있는 방)은 **개수와 상관없이 첫 응답에 모두** 준다(`selectMyRooms`). 고객 앱이 이 목록으로 내 방 필터, 방 상세, 수량 수정 화면을 그리기 때문에, 오래전에 만든 내 방이 첫 묶음 밖으로 밀리면 안 된다.
  - 그 밖의 방은 `size` 건(기본 50, 100 초과는 100, 1 미만은 `INVALID_INPUT`)씩 준다(`selectOtherRooms`). 첫 응답은 두 가지를 합쳐 목록 순서로 정렬한 배열이다.
  - 다음 묶음은 앞에서 받은 마지막 방(내 방 제외)의 상태와 번호를 `afterStatus`(`OPEN`·`FULL`)·`afterId` 로 함께 보내 받는다. 내 방은 다시 주지 않는다. 방 번호로 지금 상태를 찾아 쓰지 않고 앱이 본 상태를 받는 것은, 그 방이 읽는 사이 다 차서 아래로 내려가도 모집 중인 방의 남은 부분을 건너뛰지 않게 하려는 것이다(다 찬 방은 아래 구역에서 한 번 더 올 수 있고, 앱이 방 번호로 겹친 것을 합친다). 둘 중 하나만 보내거나 `CANCELED` 를 보내면 `INVALID_INPUT` 이다.
- **수량**: 모인 수량과 인원은 저장하지 않는다. 방 행을 잠근 상태에서 취소되지 않은 주문의 품목을 상품마다 센다.
- **잠그는 순서**: 방이나 방의 주문을 바꾸는 요청은 고객·쇼퍼·자동 취소 모두 방 행을 가장 먼저 잠근다(고객·자동 취소는 `SplitRoomMapper.lockRoom`, 쇼퍼는 `SplitRoomService.lockRoom`). 그다음은 주문, 상품, 고객 순서다. 트랜잭션은 `READ_COMMITTED` 다. MySQL 기본값은 첫 조회 시점을 계속 보여 줘서, 잠그기 전에 조회가 하나라도 있으면 기다리는 동안 바뀐 주문과 품목을 못 본다. 수량 수정·나가기·삭제는 잠그기 전에 잠그지 않는 조회로 자격(방장인지, 참여했는지)을 확인하고, 통과했을 때만 잠근 뒤 다시 확인한다.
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
- 수락한 뒤의 동작과 상세 조회는 담당 쇼퍼만 할 수 있다(아니면 403). 수락 전(`PLACED`) 상세는 승인된 쇼퍼도 볼 수 있다(고객 정보를 가리는 기준은 아래 "쇼퍼에게 주는 고객 정보"). 상세 조회는 권한 확인과 응답을 같은 시점으로 읽어서(`REPEATABLE_READ`), 여는 사이에 다른 쇼퍼가 수락해도 그 주문의 전화번호·전체 주소가 나가지 않는다. 승인이 만료된 쇼퍼는 새 주문은 못 맡지만 이미 맡은 주문은 끝까지 처리한다.
- `GET /api/shopper/orders/available` 은 `PLACED` 상태인 주문(먼저 들어온 순), `GET /api/shopper/orders` 는 내가 맡은 주문이다. 두 목록 모두 한 번에 `size` 건(기본 50, 최대 100, 1 보다 작으면 400 `INVALID_INPUT`)만 주고 응답은 배열이다.
  - 수락 대기 목록은 `created_at, id` 오름차순이다. `afterId` 에 앞에서 받은 마지막 주문 번호를 보내면 그 주문의 `(created_at, id)` 보다 뒤에 오는 것을 준다. 그 주문이 그사이 수락·취소돼 목록에서 빠졌어도 자리 표시로 쓰고, 없는 주문 번호면 빈 목록이다.
  - 내 주문은 진행 중인 주문(`ASSIGNED`~`DELIVERING`)을 먼저 **개수와 상관없이 모두** 주고, 그 뒤에 끝난 주문(`COMPLETED`·`CANCELED`)을 `created_at DESC, id DESC` 로 `size` 건 준다. 쇼퍼 앱이 이 목록으로 지금 할 일(진행 중인 주문, 소분 배달, 위치 보내기)을 찾기 때문에, 오래전에 수락해 멈춰 있는 주문이 첫 묶음 밖으로 밀리면 안 된다. `beforeId` 에 앞에서 받은 마지막 끝난 주문 번호를 보내면 그보다 오래된 끝난 주문만 준다(진행 중인 주문은 다시 주지 않는다). `beforeId` 가 내가 맡았다가 끝난 주문이 아니면 빈 목록이다.
- **배달비 정산**: `GET /api/shopper/settlements?period=DAY|WEEK|MONTH` 는 내가 그 기간(한국 날짜, 완료 시각 기준)에 완료한(`COMPLETED`) 주문 한 건마다 3,500원으로 계산한다. 하루는 주문별, 1주일(월~일)은 날짜별, 한 달은 주별로 준다. 달의 첫 주와 마지막 주는 그 달의 날짜로 자르고, 배달이 없는 날과 주는 뺀다. 상품값과 대행 수수료는 넣지 않고, 고객이 할증 배송비를 냈어도 같은 금액이다. 소분 주문은 배송지마다 주문이 따로라 배송지 한 곳이 한 건이다. 조회할 때 계산하고 저장하지 않으며, 송금 기능은 없다(SCRUM-122).
- **소분 주문**: 모집 중인 방의 주문은 목록에 없고 id 로 열거나 수락할 수도 없다. 다 찬 방은 목록에 1건(주문 id 가 가장 작은 것)만 보이고, 응답의 `splitRoom.orders` 에 방의 주문이 매장에서 가까운 순으로 모두 들어 있다. 배송지의 주소와 거리를 주는 기준은 위 "쇼퍼에게 주는 고객 정보"와 같다(수락 전과 배달을 마친 배송지는 동네까지만, 거리는 null). 수락·매장 도착·담음·품절·결제·배송 출발은 방의 주문 전체에 한 번에 적용되고, 영수증·문 앞 완료는 연 주문에만 적용된다. `splitRoom.status` 는 가장 덜 진행된 주문의 상태라서 모든 배송지를 마쳐야 `COMPLETED` 다. 상세의 품목은 방의 상품마다 1묶음이다. 한 상품이 품절이면 방의 주문에서 그 품목만 환불하고, 품목이 모두 품절된 주문만 취소한다. 모든 주문이 취소되면 방도 `CANCELED` 가 된다. 소분 주문은 상품 누적 주문 수를 올리지 않는다.
- **배송 중 위치와 배달 현황**(2026-12-23): 쇼퍼 앱은 배송 중에 10초마다 `POST /api/shopper/location` 으로 위도·경도를 보낸다. 서버는 그 쇼퍼에게 `DELIVERING` 주문이 있을 때만 마지막 위치와 받은 시각을 메모리에 두고 `{"delivering": true}` 를, 없으면 기억한 위치를 지우고 `false` 를 답한다(앱이 보내기를 멈춘다). 서버가 한 대라 DB 테이블은 없고, 서버를 다시 켜면 다음 위치가 올 때까지 추정으로 돌아간다.
- 고객의 `GET /api/orders/{orderId}` 는 `DELIVERING` 일 때 `delivery` 를 함께 준다. 길은 매장 → 나보다 먼저 받는 배송지 → 내 배송지를 직선으로 이은 것이고 내 배송지가 100% 다. 소분 주문의 배송 순서는 쇼퍼 화면과 같이 매장에서 가까운 순(같으면 주문 id 순)이다. 60초 안에 받은 위치가 있으면 다음 배송지까지 남은 직선거리로 쇼퍼를 놓고(`estimated` false), 없으면 마지막으로 아는 지점(출발 시각, 앞 배송지의 완료 시각, 그보다 나중에 받은 위치)에서 시속 20km 로 왔다고 추정한다(`estimated` true, 구간의 90% 까지). 한 구간은 0.3km 보다 짧게 보지 않는다. 지난 시간은 MySQL 에서 `TIMESTAMPDIFF` 로 구한다. 응답에는 쇼퍼 위치(%), 쇼퍼와 내 프로필 사진, 나보다 먼저 들를 남은 배송지 수(`remainingStopsBeforeMe`)만 있다. 쇼퍼의 좌표와 다른 고객의 이름·사진·주소는 없다(앱도 막대에 쇼퍼와 나만 그린다).
- **쇼퍼에게 주는 고객 정보**(2026-12-28): 고객 전화번호·요청 사항·전체 주소는 담당 쇼퍼가 있고 주문이 `OrderStatus.isShopperWorking()`(`ASSIGNED`~`DELIVERING`)일 때만 준다. 수락 전과 수령 완료·취소 뒤에는 전화번호와 요청 사항은 null, 주소는 동네까지만 준다(상세 조회와 동작 응답 모두). 문 앞 완료와 전 품목 품절의 응답부터 그렇다. 소분 방의 `splitRoom.orders` 는 주문마다 그 주문의 상태로 판단해서, 먼저 배달을 마친 배송지만 동네까지로 돌아간다. 주소를 동네까지만 줄 때는 `distanceFromStoreM` 도 null 이다(길 이름과 매장 거리를 함께 알면 배송지가 한두 곳으로 좁혀진다). 배달 순서는 응답에 싣는 값과 상관없이 좌표로 계산한 거리 순이다.

---

## 8. 알림 (알림함 + FCM)

```mermaid
sequenceDiagram
    participant S as 서비스 (트랜잭션 안)
    participant N as NotificationServiceImpl
    participant DB as MySQL
    participant E as FcmDispatcher (2스레드, 대기열 1,000)
    participant F as FCM HTTP v1
    S->>N: notify(userId, type, 제목, 본문, orderId)
    N->>DB: INSERT notification (같은 트랜잭션)
    N->>N: afterCommit 에 발송 등록
    Note over S,DB: 커밋. 롤백되면 여기서 끝나고 FCM 은 나가지 않는다
    N->>E: 발송 작업 (대기열이 차면 버린다. 요청 스레드는 보내지도 기다리지도 않는다)
    E->>F: data 메시지 (type, orderId, title, body, userId, unreadCount), 알림은 priority high
    F-->>E: 5xx·연결 오류면 10초 뒤 한 번 더 보낸다. 4xx 는 다시 보내지 않는다
```

- 주문 상태 알림은 고객에게만 간다. 문구는 맡기는 쪽(`order`·`shopper`·`splitroom`)이 `OrderStatusNotice` 로 고르고, `notification` 은 `notify(userId, STATUS_CHANGED, 제목, 본문, orderId)` 로 저장·발송한다. 쇼퍼는 회원권 심사 결과(알림함 + FCM)와 새 주문(FCM 만)을 받는다.
- 새 주문(`notifyNewOrder`)은 회원권 승인이 유효하고 FCM 토큰이 있는 쇼퍼 모두에게 간다. 소분 주문은 만들 때가 아니라 방이 다 찰 때 한 번 간다. 수락·고객 취소·자동 취소로 주문이 목록에서 빠지면 같은 쇼퍼들에게 제목 없는 FCM 을 보내 목록만 다시 불러오게 한다(`refreshAvailableOrders`).
- 소분 방이 바뀌면 **그 방에 있는 고객**(방장과, 취소되지 않은 주문이 있는 참여자)에게만 제목 없는 FCM(`type: SPLIT_ROOM_CHANGED`, `roomId`)을 보내 방 목록과 방 상세를 다시 불러오게 한다(`refreshSplitRooms(roomId, memberIds)`). 알림함에는 남기지 않는다. 누구에게 보낼지는 `splitroom` 이 정한다(`SplitRoomMapper.selectMemberIds`): 바꾼 본인(앱이 응답으로 화면을 고친다)과 같은 일로 제목 있는 알림을 받는 고객("소분 방이 다 찼어요", "주문이 취소됐어요". 앱은 알림을 받아도 방 목록을 다시 받는다)은 뺀다.

  | 바뀐 일 | 신호를 받는 고객 |
  |---|---|
  | 방 만들기, 방 삭제(참여자가 없을 때만 된다) | 없음. 그 방에 다른 고객이 없다 |
  | 참여, 수량 수정 | 방장과 다른 참여자. 이 일로 방이 다 차면 참여자는 알림을 받으므로 참여하지 않은 방장만 |
  | 수량 수정인데 수량이 그대로 | 없음. 저장도 하지 않는다 |
  | 나가기 | 방장과 남은 참여자. 나간 고객은 본인이라 빠진다 |
  | 자동 취소(모집 마감, 쇼퍼 없음) | 참여자는 취소 알림을 받으므로 참여하지 않은 방장만 |
  | 쇼퍼의 품절 처리로 주문이 하나라도 취소 | 방장과 주문이 남은 참여자. 취소된 고객은 취소 알림을 받는다 |

  방에 없는 고객은 신호를 받지 않고, 소분 구매 탭의 10초 갱신으로 바뀐 목록을 본다.
- FCM 우선순위는 두 가지다. 알림을 띄우는 메시지는 `FcmSender.send`(high), 알림을 띄우지 않는 소분 방 신호와 수락 대기 목록 갱신(`refreshAvailableOrders`)은 `FcmSender.sendSilent`(normal)로 보낸다. 알림 없는 메시지를 high 로 계속 보내면 FCM 이 그 기기의 우선순위를 낮추기 때문이다. 쇼퍼 앱은 우선순위와 상관없이 받은 신호로 목록을 다시 받고, 늦게 와도 화면을 다시 열거나 당겨서 새로 고치면 된다. 담음(`refreshOrder`)은 제목이 없지만 아직 `send` 를 쓴다(`TODO:` 고객이 주문 상세를 보고 있을 때 늦지 않는지 실제 FCM 으로 확인한 뒤 `sendSilent` 로 옮길지 정한다).
- **발송 대기열(`FcmDispatcher`)**: 커밋 뒤 푸시를 대기열에 넣기만 하고 요청 스레드는 바로 돌아간다. 발송 스레드는 2개, 대기열은 1,000건(`bigcart.fcm.queue-capacity`)이다. 넣을지는 `PushQueuePolicy` 가 정한다: 제목 없는 신호는 대기열이 절반 이하일 때만, 알림은 가득 찰 때까지 받는다. 못 넣은 푸시는 버린다(요청 스레드가 대신 보내지 않는다). 대기열에서 1분(`max-queue-wait`)을 넘긴 푸시도 보내지 않고 버린다. 버려도 알림함 행은 남아 있어 앱이 화면을 열면 보인다.
- **타임아웃과 다시 보내기**: FCM 호출은 연결 3초, 응답 10초(`connect-timeout`·`read-timeout`)를 넘기면 끊는다. 5xx 와 연결 오류(타임아웃 포함)만 10초(`retry-delay`) 뒤에 한 번 다시 보내고, 4xx 는 다시 보내지 않는다(FCM 문서: 400·401·403·404 는 다시 보내지 않는다. 429 도 여기서는 다시 보내지 않는다). 다시 보낼 때도 대기 시간 1분을 넘겼으면 버린다. 액세스 토큰을 받는 호출은 Google 인증 라이브러리의 기본 타임아웃(20초)을 쓴다.
- **죽은 토큰 정리**: FCM 이 404 `UNREGISTERED` 로 답하면 그 토큰을 지운다. 400 `INVALID_ARGUMENT` 는 요청 내용이 틀려도 오는 답이라, FCM 문서의 "토큰이 올바르지 않다"는 예시와 모양이 같을 때만(FCM 오류 상세가 있고, 잘못된 필드 목록은 없고, 문구가 같을 때) 지운다(`FcmErrorResponse`). 지울 때는 `MemberService.clearFcmTokenIfSame` 으로 회원의 토큰이 보낼 때 쓴 값과 같을 때만 지워서, 그사이 새로 등록한 토큰은 건드리지 않는다. 오류 응답의 모양은 Firebase 공식 문서(2026-12-30 확인)를 따랐고 실제 FCM 으로는 확인하지 못했다.
- **발송 로그**: 실패마다 찍지 않고 1분(`stats-interval`)마다 한 줄로 모아 찍는다(다시 보낼 실패, 거절, 지운 토큰, 종류(알림·신호)와 사유(대기열 참·오래 기다림·서버 종료)별로 버린 건수). 보내기만 성공한 구간은 찍지 않는다. 이 요약에는 토큰과 본문이 들어가지 않는다.
- **서버가 내려갈 때**: 새 푸시를 받지 않고, 대기 중인 푸시를 15초(`shutdown-wait`)까지 보낸 뒤 남은 것은 버리고 건수를 로그에 남긴다. 다시 보내려고 기다리던 푸시는 바로 버린다. `compose.prod.yaml` 은 컨테이너를 멈출 때 30초를 기다린다(`stop_grace_period`).
- **오래된 알림 삭제**: `NotificationCleanupScheduler` 가 매일 새벽 4시 45분(서울)에 만든 지 90일(`bigcart.notification.retention-days`)이 넘은 알림을 1,000건씩 나눠 지운다(한 번에 한 트랜잭션, 하룻밤에 최대 1,000번). `notification.created_at` 인덱스(`idx_notification_created`)를 쓴다. 회원별 개수 상한은 두지 않는다.
- FCM 은 데이터 메시지만 보낸다. `type` 은 `ORDER_STATUS_CHANGED`, `ITEM_STATUS_CHANGED`, `NOTICE` 중 하나이고, 앱은 열려 있는 주문 화면을 다시 조회한다.
- 모든 FCM 에 받는 회원 번호 `userId` 를 넣는다. 로그아웃이나 토큰 등록이 서버에 닿지 못하면 앞 계정의 푸시가 계속 오는데, 앱은 지금 로그인한 회원 것이 아니면 버린다.
- 알림함에 저장하는 FCM 에는 그 알림까지 센 안 읽은 알림 수 `unreadCount` 를 넣는다. 고객 앱이 앱 아이콘 숫자로 쓴다. 새 주문과 화면 갱신용 FCM 에는 없다.
- 담음(`pick`)은 알림함에 남기지 않고 FCM 만 보낸다(`refreshOrder`).
- 알림함 조회(`GET /api/notifications`)는 최근 50건. `read` 는 `notification.read_at` 이 있으면 `true` 다.
- 모두 읽음(`POST /api/notifications/read-all`)은 앱이 알림함을 열 때 부른다. `UPDATE notification SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL` 한 문장이라 본인 알림만 바뀌고, 이미 읽은 알림의 시각은 그대로다. 여러 번 불러도 결과가 같다(204).
- 알림 삭제(`DELETE /api/notifications/{notificationId}`)는 본인 알림만 지운다. `WHERE id = ? AND user_id = ?` 조건으로 한 번에 지워 주인까지 확인하고, 지운 행이 없으면 없는 알림과 남의 알림을 나누지 않고 404 `NOT_FOUND` 로 답한다.
- 토큰은 `PUT /api/members/me/fcm-token` 으로 등록하고, 그 기기에서 로그아웃할 때 지운다(5.1). 토큰은 255자까지, 빈칸과 제어 문자가 없는 ASCII 글자만 받는다(400 `INVALID_INPUT`. FCM 문서가 토큰의 글자와 길이를 정해 두지 않아 넉넉히 잡았다). 등록할 때 같은 토큰을 가진 다른 회원의 토큰은 같은 트랜잭션에서 비운다. 그래서 한 폰에는 마지막으로 등록한 계정의 알림만 간다. 이 트랜잭션은 `READ_COMMITTED` 로 연다. `fcm_token` 에 인덱스가 없어 기본 격리 수준에서는 토큰이 같은 행을 찾느라 읽은 모든 회원 행이 커밋까지 잠기는데, `READ_COMMITTED` 에서는 실제로 바꾼 행만 잠긴다. 키 파일이 없으면 `LogOnlyFcmSender` 가 로그만 남긴다.

---

## 9. A02 후기 요약

```mermaid
flowchart LR
    D["상품 상세 조회"] --> Q{후기 5개 이상?}
    Q -- 아니오 --> NONE[요약 없음]
    Q -- 예 --> C[저장된 요약을 바로 응답]
    C --> T{"다시 만들 때인가?<br/>요약 없음 · 후기 5개 증가 ·<br/>후기 수정·삭제"}
    T -- 예 --> L{"불러도 되나?<br/>실패 뒤 대기 · 10분 간격 ·<br/>차단기 · 하루 상한"}
    L -- 아니오 --> SKIP[이번에는 만들지 않음]
    L -- 예 --> G["@Async 생성 요청<br/>reviewSummaryExecutor"]
    G --> AI["AI API (Chat Completions)<br/>json_schema strict, 10초"]
    AI --> V{3줄 검사 통과?}
    V -- 예 --> SAVE[(review_summary 저장)]
    V -- 아니오 --> RETRY["한 번 더 시도. 그래도 실패면<br/>review_summary_state 에 적고 10분 뒤부터"]
```

- 상품 상세 응답은 생성을 기다리지 않는다. 후기가 처음 5개가 된 직후에는 요약이 없고, 생성이 끝난 뒤 조회부터 보인다.
- 입력은 상품 이름과 최근 후기 100개, 출력은 제품 특징 두 문장(`feature`, `goodToKnow`)과 추천 대상 한 줄이다. 줄마다 50자 이하, 한 문장, "요" 또는 "분"으로 끝나야 통과하고, 어긋나면 자르거나 고치지 않고 실패로 본다. 통과하면 두 문장을 줄바꿈으로 이어 `features` 한 값으로 저장하고 앱에도 그대로 준다.
- 다시 만드는 때(`ReviewSummaryRule`): 요약이 없을 때, 요약한 뒤 후기가 5개 늘었을 때, 후기 수가 요약할 때보다 줄었을 때, 요약한 뒤 후기를 고치거나 지웠을 때. 후기를 고치거나 지우면 같은 트랜잭션에서 `review_summary_state.change_seq` 를 올리고, 요약을 저장할 때는 만들기 시작하면서 읽은 값을 `summarized_seq` 에 적는다. 두 값이 다르면 다시 만든다(만드는 사이에 바뀐 후기도 놓치지 않는다). 새로 쓴 후기는 이 값을 올리지 않고 "5개 늘면" 규칙을 따른다.
- 같은 상품은 `bigcart.ai.min-regenerate-interval`(10분)에 한 번까지만 다시 만든다. 그래서 고치거나 지운 뒤 길면 10분 동안 옛 요약이 보인다. 후기가 5개 아래로 내려가면 저장된 요약이 있어도 주지 않는다.
- AI 호출 상한(2026-12-30, `ReviewSummaryCallGuard`)
  - 하루 `bigcart.ai.daily-call-limit`(1,000)번. `review_summary_daily_call` 에 한국 날짜별로 세고 재시도도 센다. DB 에 있어서 서버가 다시 떠도 이어진다. 상한에 걸려 부르지 못한 것은 실패로 세지 않는다.
  - 상품별 실패 기록. 두 번 모두 실패하면 `review_summary_state` 에 실패 횟수와 다시 해 볼 시각을 적는다. 간격은 10분에서 시작해 실패할 때마다 두 배, 최대 24시간이고 성공하면 지운다. 저장하다 난 오류도 실패로 센다.
  - 차단기. 생성이 5번 연달아 실패하면 30분 동안 모든 상품의 생성을 멈춘다. 서버 메모리에만 있다.
  - API 키가 비어 있으면 생성을 시작하지 않고 실패로도 세지 않는다.
- 실행기는 2스레드, 큐 50 이다. 큐에 넣기 전에 다시 만들 때인지와 불러도 되는지를 먼저 보고(`ReviewSummaryGenerator.isDue`), 이미 줄을 섰거나 만드는 중인 상품은 다시 넣지 않는다. 큐가 차서 넣지 못하면 표시를 풀고 다음 조회 때 다시 요청한다. 실행할 때 요약이 아직 필요한지 다시 확인해 모델을 한 번만 부른다(SCRUM-79).
- AI API 를 부르는 동안에는 DB 연결을 쥐지 않고, 저장만 짧은 트랜잭션으로 한다. 요약 상태를 읽다가 오류가 나도 상품 상세는 저장된 요약으로 답한다.
- 프롬프트 원문은 `review/client/ReviewSummaryPrompt.java`, 제출용 사본은 `docs/prompts/A02_후기_3줄_요약.md`.
- 후기는 받은 품목(수령 완료 주문의 담은 품목)에만 품목당 1개 쓸 수 있다. 쓰거나 고치거나 지우면 `product` 행을 잠그고 평점 평균과 후기 수를 다시 계산한다. 고치기·지우기는 요약을 다시 만들라는 표시(`change_seq`)도 함께 남긴다. 지우는 처리는 `ReviewServiceImpl.removeReview` 한 곳에 있다.
- 쓰기·고치기 기한(`ReviewWindow`): 배달 완료일(`orders.completed_at` 의 날짜, 한국 시간)부터 쓰기는 `bigcart.review.write-window-days`(30)일째 날의 끝까지, 고치기는 `edit-window-days`(90)일째 날의 끝까지다. 12월 1일에 받았으면 12월 31일 23:59 까지 쓸 수 있다. 지우기는 기한이 없다. 지나면 409 `REVIEW_WRITE_EXPIRED`·`REVIEW_EDIT_EXPIRED`. 완료 시각이 없는 옛 주문은 `orders.created_at`, 주문 품목이 없는 시드 후기는 `review.created_at` 을 기준으로 삼는다.
- 기한은 서버가 내려 준다. 주문 상세의 받은 품목에 `reviewableUntil`·`reviewable`(`OrderServiceImpl` 이 `ReviewService.writeWindow` 에 묻는다, 4장 38번), `GET /api/reviews/{reviewId}`(작성자만) 응답에 `editableUntil`·`editable`.
- 본문 검사: `@PlainMultilineText`(4장 `global/validation`)를 통과하면 `ReviewContent.normalize` 가 `\r\n` 을 `\n` 으로 바꾸고, 줄 끝 공백과 앞뒤 빈 줄을 지우고, 이어진 빈 줄을 하나로 줄인다. 그러고도 20줄을 넘으면 400 `INVALID_INPUT` 이다.
- 후기 신고(`review/report`): 로그인한 회원이면 역할과 상관없이 신고할 수 있다. 사유 6가지(`ReviewReportReason`)에 한 줄 설명(200자까지, 기타는 필수). 검사 순서는 설명 → 후기가 있는지(404) → 내 글인지(`REVIEW_REPORT_OWN`) → 신고자 회원 행 잠금(탈퇴한 회원이면 401) → 이미 신고했는지(`REVIEW_ALREADY_REPORTED`) → 최근 24시간 신고 수(`REVIEW_REPORT_LIMIT_EXCEEDED`). 회원 행을 잠그고 `READ_COMMITTED` 트랜잭션에서 세므로(기본 격리 수준이면 잠금을 기다린 뒤에도 그사이 커밋된 내 신고가 보이지 않는다) 동시에 보내도 상한을 넘지 않고, 같은 글을 동시에 두 번 보내면 `uk_review_report_once` 가 하나를 막는다. 신고해도 글은 그대로이고, 응답과 후기 목록에는 신고 수나 신고자가 나가지 않는다.
- 관리자가 신고된 후기를 지울 때(`ReviewService.deleteByAdmin`)는 작성자가 지울 때와 같이 `product` 행, `review` 행 순서로 잠그고 평점 평균과 후기 수를 다시 계산한다. 그 글의 신고는 외래 키(`ON DELETE CASCADE`)로 함께 지워진다. 삭제·평점 다시 계산·요약 다시 만들기 표시(`change_seq`)는 작성자 삭제와 같은 `ReviewServiceImpl.removeReview` 를 탄다.

---

## 10. 회원권 심사와 관리자 웹

```mermaid
sequenceDiagram
    participant SA as 쇼퍼 앱
    participant API as POST /api/shoppers/membership
    participant DB as shopper_membership
    participant AW as 관리자 웹 /admin
    SA->>API: 회원권 사진 (JPEG·PNG)
    Note over API: 긴 변 1600px JPEG 로 다시 만들어 저장
    API->>DB: 새 줄 PENDING
    AW->>DB: 목록 조회 (사진은 관리자 세션에서만 열린다)
    AW->>DB: 승인 APPROVED 또는 반려 REJECTED + 사유
    AW-->>SA: 알림함 + FCM (NOTICE)
    Note over AW: 커밋 뒤 회원권 사진 파일 삭제
```

- 제출할 때마다 한 줄이 쌓인다. 쇼퍼의 **지금 회원권은 가장 최근에 승인된 줄**이고, **지금 심사는 가장 최근 줄**이다. 두 줄로 상태를 정하는 규칙은 `membership/domain/MembershipState`(순수 Java)에 있다: 유효한 승인이 있으면 그 뒤에 낸 사진이 심사 중이거나 반려됐어도 `APPROVED`, 없으면 가장 최근 줄의 상태다.
- 승인은 `valid_until` 까지 유효하다(처음 승인은 승인일 + 1년. 이 컬럼이 비어 있는 옛 승인 행은 `reviewed_at` 날짜 + 1년으로 본다). 그다음 날부터는 SQL 이 `EXPIRED` 로 계산하고, 쇼퍼는 다시 제출해야 한다.
- **다시 낼 수 있는 때**(`canSubmit`): 심사 중(`PENDING`)이 아니고, 승인이 유효한 동안에는 만료 30일 전부터(갱신) 또는 승인 취소가 예정돼 있을 때. 아니면 `INVALID_STATUS`.
- **만료 전 갱신**: 갱신 사진을 내도 기존 승인은 만료일까지 그대로다. 승인하면 새 줄의 `valid_until` 은 기존 만료일과 승인일 중 늦은 날 + 1년이다(일찍 갱신해도 남은 기간을 잃지 않는다). 반려돼도 기존 승인은 그대로다.
- **승인 취소**: 관리자가 지금 유효한 회원권을 사유(1~200자)와 함께 취소하면 `revoke_effective_on`(효력일) = 취소한 날 + 7일 + 1일이 들어가고 쇼퍼에게 바로 알린다(알림함 + FCM: 사유, 효력일). 효력일 전까지는 `APPROVED` 그대로 주문을 보고 수락하고, 효력일부터 SQL 이 `REVOKED` 로 계산한다(`MEMBERSHIP_NOT_APPROVED`. 맡은 주문의 진행은 승인을 보지 않으므로 끝까지 배달한다). 효력일 전에는 관리자가 되돌릴 수 있고(컬럼을 다시 비운다), 쇼퍼가 다시 낸 사진이 승인되면 그날부터 1년인 새 회원권이 된다(취소 예정이던 회원권의 남은 기간은 이어받지 않는다). 바로 끊는 취소는 없다.
- **사진이 쌓이는 양**: 올라온 사진은 `ImageReencoder` 로 실제로 읽어 긴 변 1600px JPEG 로 다시 만든다(사진이 아니면 400). 전체 심사 대기가 500건(`bigcart.membership.max-pending`)이면 새 사진을 받지 않는다(503 `MEMBERSHIP_REVIEW_BUSY`. 쇼퍼끼리는 잠그지 않아 동시에 낸 수만큼은 넘을 수 있다). 저장이 롤백되면 파일을 지우고, `MembershipPhotoCleanupScheduler` 가 매일 새벽 4시 30분에 심사 대기 행이 가리키지 않는 1시간 넘은 사진을 치운다.
- 같은 쇼퍼의 제출·승인·반려·취소·되돌리기는 `users` 행 잠금으로 줄을 세운다.
- **회원 탈퇴**: 쇼퍼가 탈퇴하면 탈퇴(`auth`)가 `MembershipService.closePendingForWithdrawal` 을 불러 심사 대기 중인 건을 반려(사유 "회원 탈퇴")로 닫고 탈퇴가 커밋된 뒤 그 사진을 지운다. 알림은 보내지 않는다. 승인된 행은 기록으로 남지만 관리자의 승인된 회원권 목록에는 나오지 않는다(`users.withdrawn_at`).
- 제출은 **사진을 다 연 뒤에** 트랜잭션을 연다(`submit` 에는 트랜잭션을 걸지 않고 `TransactionTemplate` 으로 직접 연다). 낼 수 있는 쇼퍼인지와 대기 상한을 잠금 없이 짧은 트랜잭션으로 먼저 보고 → 사진을 JPEG 바이트로 만들고 → 회원 행을 잠가 다시 확인한 뒤 저장한다. 사진을 여는 동안에는 DB 연결도 행 잠금도 쥐지 않는다. `submit` 에서 매퍼를 직접 부르면 트랜잭션이 없어도 MyBatis 가 연결을 메서드 끝까지 쥐므로, DB 를 읽는 일은 모두 그 짧은 트랜잭션 안에 둔다.
- 승인 여부(`isApproved`)는 로그인 응답의 `approved`, 쇼퍼 주문 목록·수락에서 쓴다.

관리자 웹 (`admin/`, Thymeleaf)

- 관리자 계정: 앱으로 가입할 수 없고 시드 SQL 에도 없다(비밀번호 해시를 저장소에 두지 않는다). `BIGCART_ADMIN_EMAIL`·`BIGCART_ADMIN_PASSWORD` 가 둘 다 있으면 서버가 뜰 때 `AdminAccountInitializer` 가 만든다. 그 이메일의 회원이 이미 있으면 아무것도 바꾸지 않는다(비밀번호도 그대로). 비밀번호는 8자 이상 72바이트 이하이고, 어기거나 둘 중 하나만 있으면 만들지 않고 로그만 남긴다.
- `/admin/login`: `role=ADMIN` 계정만 들어간다(BCrypt 비밀번호). 성공하면 세션 id 를 새로 바꾸고(세션 고정 방지) 세션에 관리자 id 와 CSRF 토큰을 넣는다. 같은 계정에 같은 접속 주소에서 10분에 5번 넘게 시도하면 막는다(5.1).
- `AdminSessionInterceptor`: `/admin/**`(로그인 화면 제외)에 걸린다. 세션이 없으면 로그인으로 보낸다. 세션이 있어도 요청마다 그 회원을 다시 읽어, 역할이 `ADMIN` 이 아니거나 토큰 버전이 로그인 때와 다르면(비밀번호가 바뀜) 세션을 끊고 로그인으로 보낸다. POST 는 폼의 `_csrf` 값이 세션 값과 같아야 한다(아니면 403).
- 관리자 계정은 관리자 웹으로만 쓴다. 앱 로그인(`/api/auth/login`)·아이디 찾기·비밀번호 재설정(인증번호 요청·확인)은 관리자 계정을 없는 계정과 같은 응답으로 다룬다(토큰을 주지 않고 인증번호도 보내지 않는다). 그래서 관리자 비밀번호를 잊으면 앱으로 재설정할 수 없다.
- 관리자 웹의 모든 응답(로그인 화면, 회원권 사진 포함)에는 `Cache-Control: no-store` 와 `X-Content-Type-Options: nosniff` 가 붙는다.
- 회원권 사진: `GET /admin/memberships/{id}/photo` 로만 내려준다. `card_image_url` 의 저장 경로를 회원권 폴더 바로 아래 파일로 바꿔 읽고, 심사가 끝나 지워졌으면 404. 컨트롤러 매핑과 인터셉터는 같은 방식으로 주소를 해석해서, 주소를 `//`·`/./` 로 바꿔 써도 세션 검사를 건너뛰지 못한다(SCRUM-67).
- 화면: 승인 대기 목록(`/admin/memberships`, 20건씩, 먼저 낸 것부터, 전체 대기 건수 표시) → 사진 확인 → 승인 또는 반려(사유 1~200자). 반려 알림 본문은 사유에 22자를 붙이므로 `notification.body`(255자) 안에 들어가게 200자로 막는다(SCRUM-68).
- 화면: 승인된 회원권 목록(`/admin/memberships/approved`, 20건씩, 지금 유효한 것만, 취소 예정인 것 먼저) → 승인 취소(사유 1~200자) 또는 취소 되돌리기. 승인 취소 알림 본문은 사유에 효력일까지 53자를 붙인다.
- 화면: 신고된 후기 목록(`/admin/reviews/reports`, 20건씩, 신고가 많은 순, 전체 건수 표시) → 삭제(사유 한 줄 1~200자) 또는 신고 기각. 회원권 화면과 같은 세션·CSRF 검사를 받는다(`AdminReviewController` 도 `/admin/**` 아래다). 후기 글·신고 설명·작성자 이름·상품 이름은 `th:text` 로만 넣어 HTML 로 해석되지 않는다. 신고한 회원은 화면에 나오지 않는다. 삭제 알림 본문은 "상품 이름 후기 · 사유: …" 이고 `notification.body`(255자)에 들어가게 상품 이름을 줄인다(`ReviewRemovalNotice`). 지운 글과 사유는 `review_removal` 에 남는다.
- 세션 쿠키는 `HttpOnly`·`Secure`·`SameSite=Lax` 이고, 세션 id 를 주소(`;jsessionid=`)로 넘기지 않는다. http 로 띄우는 `local` 프로필만 `Secure` 를 끈다(SCRUM-73).
- Spring Security 없이 세션과 인터셉터로만 막는다.

---

## 11. 찜 목록

고객이 상품을 찜해 두는 기능이다. 테이블은 `wishlist` 하나다. `(user_id, product_id)` 가 기본키라 같은 상품은 한 번만 들어가고, 시드 행은 없다. 찜한 시각 `created_at` 은 밀리초까지 저장해서 같은 초에 찜한 상품도 찜한 순서로 정렬한다. 같은 밀리초면 `product_id` 가 큰 상품이 먼저다.

| API | 하는 일 | 응답 |
|---|---|---|
| `GET /api/wishlist` | 내 찜 상품을 가장 최근에 찜한 순으로 준다. 모양은 상품 목록의 상품 한 개(`ProductListItemDto`)와 같다. 상품 수가 상한이라 페이지는 없다. 찜한 뒤 푸드코트 메뉴가 된 상품은 빼고 준다(찜 행은 남아 있어 분류가 돌아오면 다시 나온다) | 200, 없으면 `[]` |
| `PUT /api/wishlist/{productId}` | 찜한다. 이미 찜한 상품이면 아무것도 바꾸지 않는다(찜한 시각도 그대로라 목록 순서가 안 바뀐다) | 204. 없는 상품과 푸드코트 메뉴는 404 `NOT_FOUND` |
| `DELETE /api/wishlist/{productId}` | 찜을 푼다. 찜하지 않은 상품이나 없는 상품이어도 같다 | 204 |

- 세 API 모두 고객만 부를 수 있다. 쇼퍼와 관리자는 403 `FORBIDDEN`, 토큰이 없으면 401 `UNAUTHORIZED` 다.
- PUT 과 DELETE 는 몇 번 불러도 같은 상태가 된다. 하트를 빠르게 두 번 누르거나 네트워크 재시도가 겹쳐도 상태가 뒤집히지 않도록 토글 API 는 두지 않았다. PUT 은 이미 찜했는지 먼저 조회하지 않고 `INSERT … ON DUPLICATE KEY UPDATE user_id = user_id` 한 문장으로 처리해서, 같은 요청이 동시에 와도 중복 행이 생기지 않는다.
- 없는 상품과 푸드코트 메뉴를 막는 기준은 상품 상세와 같다(`ProductVisibility.EXCLUDED_CATEGORIES`). DB 는 푸드코트를 모르므로 서버가 막는다. 목록 조회도 같은 기준으로 거른다.
- PUT 은 상품 행(공유 잠금) → 회원 행(`MemberService.requireNotWithdrawn`) → 찜 행 순서로 읽고 쓴다. 이유와 순서는 장바구니와 같다(12장).
- 상품 목록·상세 응답에는 찜 여부(`wished`)를 넣지 않았다. 두 API 는 로그인 없이 열려 있어서, 넣으려면 선택적 인증을 새로 만들어야 한다. 앱은 `GET /api/wishlist` 로 받은 상품 id 로 하트를 칠한다.
- A01 카탈로그와 관계가 없다. 찜은 `catalog_version` 을 올리지 않는다.
- 운영 DB 에는 `db-migration/2026-12-21_wishlist.sql` 을 먼저 실행한다(14장).

---

## 12. 장바구니

고객별 장바구니다. 테이블은 `cart_item` 하나이고 기본키는 `(user_id, product_id)`, 시드 행은 없다. 상품 이름과 가격은 저장하지 않고 조회할 때 `product` 에서 읽으므로 항상 지금 가격이 나온다. 상품은 두 매장 공통이라 매장도 저장하지 않는다. 담은 시각 `created_at` 은 밀리초까지 저장하고, 같은 밀리초면 `product_id` 가 작은 상품이 먼저다.

앱은 이 장바구니의 회원별 사본을 폰(Room)에 두고 화면에 보여 준다. 바꾼 상품은 폰에 먼저 저장한 뒤 PUT 이나 DELETE 로 하나씩 보내고, 다 보내면 GET 으로 받은 목록으로 사본을 맞춘다. 못 보낸 변경은 폰에 남겨 두었다가 다음에 다시 보낸다. 앱은 PUT 이 400 이나 404 면 그 변경을 버리고 서버 목록을 따른다(`CART_FULL` 도 400 이라 옛 앱도 같다). 보낼 때는 뺀 것부터 보낸다.

| API | 하는 일 | 응답 |
|---|---|---|
| `GET /api/cart` | 내가 담은 상품을 먼저 담은 순으로 준다. 상품 목록의 상품 한 개(`ProductListItemDto`)와 같은 필드에 `quantity` 를 더한 모양(`CartItemDto`)이다. 페이지는 없다 | 200, 없으면 `[]` |
| `PUT /api/cart/{productId}` | 본문 `{"quantity": n}` 의 값으로 수량을 정한다. 더하는 것이 아니다. 담지 않은 상품이면 담고, 이미 담은 상품이면 수량만 바꾼다(담은 시각은 그대로라 목록 순서가 안 바뀐다) | 204. 수량이 없거나 1~999 밖이면 400 `INVALID_INPUT`, 없는 상품과 푸드코트 메뉴는 404 `NOT_FOUND`, 이미 100가지가 담겨 있는데 새 상품이면 400 `CART_FULL` |
| `DELETE /api/cart/{productId}` | 뺀다. 담지 않은 상품이나 없는 상품이어도 같다 | 204 |

- 세 API 모두 고객만 부를 수 있다. 쇼퍼와 관리자는 403 `FORBIDDEN`, 토큰이 없으면 401 `UNAUTHORIZED` 다. 누구의 장바구니인지는 토큰으로만 정하고, 회원 id 를 요청으로 받지 않는다.
- PUT 이 최종 수량을 받으므로 같은 요청을 다시 보내도 수량이 늘지 않는다. `INSERT … ON DUPLICATE KEY UPDATE` 한 문장이라 같은 요청이 동시에 와도 중복 행이 생기지 않는다.
- 수량 범위는 주문 품목(`OrderItemRequestDto`)과 같다. 없는 상품과 푸드코트 메뉴를 막는 기준은 찜 목록과 같다(11장).
- 합계는 주지 않는다. 금액은 `POST /api/orders/quote` 가 맡는다(6장).
- 상품은 100가지(`CartService.MAX_KINDS`)까지 담긴다. 가득 차면 새 상품만 `CART_FULL` 로 거절하고, 담긴 상품의 수량 바꾸기와 빼기는 된다. 이 값은 한 번에 주문할 수 있는 가짓수와 같다(6장). 상한이 생기기 전에 100가지 넘게 담은 장바구니는 그대로 읽히고 줄일 수 있다. 가짓수는 행을 잠그지 않고 세므로, 같은 고객의 새 상품 요청 여럿이 동시에 오면 100 을 조금 넘을 수 있다(견적과 주문이 다시 막는다). 금액은 가격이 바뀔 수 있어 여기서 막지 않는다.
- PUT 은 상품 행(공유 잠금, `ProductService.lockVisibleForShare`) → 회원 행(`MemberService.requireNotWithdrawn`, 탈퇴했으면 401) → 장바구니 행 순서로 읽고 쓴다. 주문 저장(`OrderPlacer`: 상품 → 회원)과 같은 순서이고, 배달 완료(주문 → 상품 주문 수 → 회원 Stamp)와도 상품 → 회원 방향이 같다. 전에는 FK 검사가 회원 행을 먼저, 상품 행을 나중에 잠가서 배달 완료와 서로 기다리다 한쪽이 교착으로 실패할 수 있었다.
- 일반 주문이 저장되면 주문한 상품이 장바구니에서 빠진다(`removeOrdered`, 6장). 앱은 주문이 성공하면 기기 사본에서 그 상품을 바로 지우고, 서버에는 지우라고 보내지 않는다.
- 운영 DB 에는 `db-migration/2026-12-22_cart_item.sql` 을 먼저 실행한다(14장).

---

## 13. 업로드 파일

| 폴더 | 무엇 | 파일 이름 | 열 수 있는 사람 | 지우는 때 |
|---|---|---|---|---|
| `membership/` | 쇼퍼 회원권 사진 (JPEG·PNG 를 읽어 긴 변 1600px JPEG 로 다시 만듦) | `{userId}-{uuid}.jpg` | 관리자 세션 (`/admin/memberships/{id}/photo`) | 승인·반려 커밋 뒤, 저장이 롤백되면 새 파일, 남은 파일은 매일 새벽 4시 30분 정리 |
| `door/` | 문 앞 배달 사진 (JPEG·PNG 를 받아 JPEG 로 다시 만들어 저장, 긴 변 1600px 이하) | `{orderId}-{uuid}.jpg` | 주소를 아는 누구나 | 롤백되면 새 파일 |
| `profile/` | 회원 프로필 사진 (JPEG·PNG 2MB 까지 받아 긴 변 720px 이하 JPEG 로 다시 만들어 저장) | `{uuid}.jpg` (2026-12-29 전에 올린 파일은 `{userId}-{uuid}.{확장자}`) | 주소를 아는 누구나 | 바꾸거나 지운 커밋 뒤 옛 파일, 회원 탈퇴 커밋 뒤, 롤백되면 새 파일 |

- 위치는 `bigcart.upload-dir`(운영은 Docker 볼륨 `uploads` 를 `/app/uploads` 에 연결).
- 사진은 `global/image/ImageReencoder` 를 거쳐 저장한다(문 앞 배달 사진, 2026-12-29). 요청의 Content-Type 과 파일 이름은 믿지 않고 바이트를 실제로 디코드해, 화소만으로 JPEG 를 새로 만든다. 사진이 아니거나 JPEG·PNG 가 아니면(WebP 포함) 400 `INVALID_INPUT` 이고, EXIF(촬영 위치)와 사진 뒤에 덧붙인 내용은 저장되지 않는다. EXIF 방향값은 반영해 세워서 저장한다.
- 사진 하나가 서버 메모리와 CPU 를 붙잡지 못하게 묶는다(상수는 모두 `ImageReencoder`, 운영과 같은 1GB 컨테이너에서 재서 정했다). 넘으면 디코드하지 않고 400 `INVALID_INPUT` "사진이 너무 커요." 다.
  - 가로×세로 4096×3072(약 1258만) 화소까지, 한 변 8000px 까지. 앱은 긴 변 1600px 이하로 줄여 보낸다.
  - 점진식 JPEG 처럼 여러 번에 나눠 담은 JPEG 는 400만 화소까지(디코더가 그림 전체를 JVM 힙 밖 메모리에 올린다).
  - 디코드한 그림은 48MB 까지. 넘을 그림(16비트 PNG 등)은 화소를 더 건너뛰며 읽는다.
  - 동시에 2장까지만 연다. 3초 안에 자리가 나지 않으면 503 `SERVER_BUSY`("지금 요청이 많아요. 잠시 후 다시 시도해 주세요."). 요청은 잘못이 없고 잠시 뒤 다시 보내면 된다. 이 코드를 모르는 옛 앱은 5xx 로 보고 "잠시 후 다시 시도해 주세요."를 보여 준다.
- 사진은 DB 트랜잭션을 열기 전에, 행을 잠그기 전에 연다(문 앞 배달 사진: `ShopperOrderServiceImpl.doorDelivered`). 담당 쇼퍼인지와 주문 상태를 잠그지 않고 먼저 확인하고, 사진을 JPEG 로 만든 뒤 트랜잭션을 열어 잠그고 다시 확인한다. 사진을 여는 동안에는 DB 연결도 쥐지 않는다. `@Transactional(propagation = NOT_SUPPORTED)` 메서드에서 매퍼를 바로 부르면 MyBatis 가 그 연결을 메서드가 끝날 때까지 쥐므로, 먼저 하는 조회도 짧은 트랜잭션(`TransactionTemplate`)으로 감싼다.
- `/uploads/**` 응답에는 `X-Content-Type-Options: nosniff` 가 붙는다.
- `WebMvcConfig` 는 허용 목록 폴더(`door`, `profile`)만 `/uploads/폴더/**` 주소로 내려준다. 폴더마다 위치를 따로 잡아, 주소를 `./`·`//`·`../` 로 바꿔 써도 그 폴더 밖 파일은 열리지 않는다. 새 업로드 폴더를 공개하려면 허용 목록에 넣어야 한다.
- DB 에는 `/uploads/폴더/파일명` 경로만 저장한다(`orders.delivery_photo_url`, `users.profile_image_url`, `shopper_membership.card_image_url`).
- 프로필 사진을 바꾸거나 지울 때는 `users` 행을 `FOR UPDATE` 로 잠그고 옛 주소를 읽는다. 같은 회원의 요청이 겹쳐도 DB 가 가리키는 파일 하나만 남는다.
- 프로필 사진은 DB 트랜잭션을 열기 전에 연다(`MemberServiceImpl.updateProfileImage` → `ProfileImageStorage.reencode`). 사진이 아니거나 2MB 를 넘는 요청은 DB 에 닿지 않고 400 으로 끝나고, 사진을 여는 동안에는 DB 연결도 회원 행 잠금도 쥐지 않는다. JPEG 를 만든 뒤에 트랜잭션을 열어 회원 행을 잠그고 저장한다. 공개 주소로 내려가는 파일 이름에는 회원 번호를 넣지 않는다.
- 영수증 사진은 받지 않는다(2026-12-21). 이전에 올라온 파일은 운영 볼륨의 `receipt/` 폴더에 남아 있다. 더는 공개하지 않으니 필요 없으면 직접 지운다.

---

## 14. DB

MySQL 8.4, `utf8mb4`, 시간대 `+09:00`. 컬럼 전체는 `db/01_schema.sql`, 설명과 ERD 는 `docs/BigCart DB 설계.md`.

테이블은 23개다. 테이블마다 하는 일은 `docs/BigCart DB 설계.md` 3장에 있다.

- **처음 만들 때**: 스키마 `src/main/resources/db/01_schema.sql`, 그다음 시드 `db-seed/` 의 `02_seed_base` → `03_seed_product` → `04_seed_review` → `05_seed_order` → `06_seed_product_detail`. 로컬 MySQL(`compose.yaml`, 볼륨이 비어 있을 때 한 번)과 테스트(Testcontainers)는 스키마와 시드를 모두 넣는다. 운영(`compose.prod.yaml`)은 스키마만 넣는다. 시드에는 시연 계정과 그 비밀번호 해시가 있어서 jar 와 운영 DB 초기화에서 뺐다. 운영에 필요한 설정값·매장·상품은 `db-seed/` 파일을 손으로 실행해 넣는다(`docs/BigCart 서버 배포.md`). 관리자 계정은 시드에 없다(10장).
- **운영 DB 변경**: 볼륨을 지울 수 없으므로 `db-migration/날짜_내용.sql` 을 VM 에서 손으로 실행한다. 지금까지 30개(`2026-12-14_remove_pickup`, `2026-12-17_add_user_nickname`, `2026-12-18_catalog_image_url`, `2026-12-19_recount_total_order_count`(선택, 누적 주문 수 다시 세기), `2026-12-20_notification_read_at`, `2026-12-20_store_coordinates`, `2026-12-21_wishlist`, `2026-12-21_product_detail`(실행 뒤 배포하고 `db-seed/06_seed_product_detail.sql` 도 실행), `2026-12-21_drop_receipt_image_url`(새 서버를 배포한 뒤에 실행), `2026-12-22_cart_item`, `2026-12-22_user_address`, `2026-12-22_product_share_unit_count`, `2026-12-22_split_room`(이 넷은 새 서버를 배포하기 전에 실행), `2026-12-22_split_room_product`(배포하기 전에 실행), `2026-12-22_split_room_product_cleanup`(배포한 뒤에 실행), `2026-12-22_add_deli_products`(배포와 순서 상관없음), `2026-12-22_review_summary_features`(배포하기 전에 실행), `2026-12-22_review_summary_features_cleanup`(배포한 뒤에 실행), `2026-12-22_user_profile_image`(배포하기 전에 실행), `2026-12-22_delivery_time`(배포하기 전에 실행), `2026-12-22_delivery_time_cleanup`(배포한 뒤에 실행), `2026-12-23_product_image_fill`, `2026-12-28_user_token_version`(배포하기 전에 실행. 없으면 새 서버에서 로그인과 로그인이 필요한 API 가 모두 실패한다), `2026-12-28_order_client_key`(배포하기 전에 실행. 없으면 새 서버에서 주문 저장이 실패한다), `2026-12-29_membership_renewal_revoke`(배포하기 전에 실행), `2026-12-29_users_withdrawn_at`(배포하기 전에 실행), `2026-12-29_user_address_drop_recipient`(새 서버가 뜬 뒤에 실행), `2026-12-30_review_summary_state`(배포하기 전에 실행. 없으면 새 서버에서 후기 고치기·지우기가 실패한다), `2026-12-30_review_report`(배포하기 전에 실행. 없으면 새 서버에서 후기 신고와 관리자 삭제가 실패한다), `2026-12-30_notification_created_index`(배포하기 전에 실행. 없어도 서버는 돌고 새벽의 알림 삭제가 느릴 뿐이다)). 스키마를 바꾸면 `01_schema.sql` 과 마이그레이션 스크립트를 함께 고친다.
- **시연용 소분 방**: `db-demo/split_rooms.sql` 을 마이그레이션과 같은 방법으로 실행한다. 실행한 날 기준 배송일로 방 3개가 새로 생긴다.
- **시연용 대량 후기**: `db-demo/reviews.sql` 을 같은 방법으로 실행한다. 가상 작성자 989명이 상품 400개에 후기 19,651개를 단다(신라면은 후기 4개 시연을 위해 뺐다). 여러 번 실행해도 결과가 같고, 시드 후기와 고객이 쓴 후기는 건드리지 않는다. AI 요약은 넣지 않으며 상품 상세를 열 때 서버가 만든다.
- **카탈로그 버전**: A01 카탈로그에 들어가는 상품 정보가 바뀌면 `app_setting.catalog_version` 을 올린다(시드 9). 앱은 버전이 다를 때만 전체를 다시 받는다. 수령 완료로 누적 주문 수(인기도)가 바뀌면 서버가 매일 04:00(KST)에 1 올린다. 지난 버전 이후 수령 완료된 주문이 없으면 그대로 둔다(`CatalogServiceImpl`, SCRUM-70).
  - 서버는 스냅샷(상품 약 400개, 113KB)을 버전마다 한 번만 만들어 메모리에 둔다. 요청마다 DB 에서 버전만 읽고, 둔 것과 같으면 상품 표를 다시 읽지 않는다. 버전이 다르면(올랐든, DB 를 되돌려 내렸든) 버전과 상품을 한 트랜잭션에서 읽어 새로 만든다.
  - 그래서 **상품을 SQL 로 직접 고치고 버전을 올리지 않으면 서버를 다시 띄울 때까지 옛 내용이 나간다**(전에는 버전이 다른 앱에게 요청할 때마다 새로 읽어 주었다). 상품 데이터를 바꾸는 SQL 에는 버전 올리기를 같이 넣는다. 인기도도 버전이 오를 때(새벽 4시)만 응답에 반영된다.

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
- Caddy 뒤에 있으므로 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 로 `X-Forwarded-*` 를 믿는다. 로그인 시도 제한이 보는 접속 주소가 이 값이다. Caddy 는 클라이언트가 보낸 `X-Forwarded-For` 를 버리고 실제 접속 주소를 넣으므로 밖에서 속일 수 없다. 서버의 8080 포트는 밖으로 열지 않는다.
- 이미지 빌드에서는 테스트를 돌리지 않는다. 테스트는 GitHub Actions 의 `test-server` 작업이 돌리고, 통과해야 배포한다.
- 자세한 절차는 `docs/BigCart 서버 배포.md`.

---

## 16. API 목록

Swagger: `/swagger-ui.html` (OpenAPI JSON `/v3/api-docs`). 요청·응답 필드는 Swagger 를 본다. `local` 프로필로 띄운 로컬 서버에서만 열리고, 운영 서버에서는 꺼져 있어 404 다.

앱 API 70개와 관리자 웹 14개의 경로, 필요한 로그인은 `docs/BigCart 개발 명세서.md` 9장의 표에 있다.

---

## 17. 테스트

실행: `cd server && ./mvnw test` (Docker 필요). Testcontainers 가 MySQL 8.4 컨테이너를 테스트 JVM 에 한 번 띄우고 스키마(`db/01`)와 시드(`db-seed/02~06`)를 넣는다(아래 "테스트 DB"). 2026-12-22 프로필 사진을 더한 뒤 기준 35개 클래스 264개 모두 통과(로컬 Mac, 1분 59초). 2026-12-23 배달 현황을 더한 뒤 37개 클래스 318개 모두 통과(Windows, `surefire:test` 로 3묶음으로 나눠 실행). 2026-12-28 로그인 시도 제한·토큰 버전 등 인증을 보강한 뒤 41개 클래스(`ServerApplicationTests` 포함) 386개 모두 통과(로컬 Mac, 1분 57초). 같은 날 주문 보강(고객이 본 금액 확인, 같은 주문 다시 보내기, 주문 목록 나눠 읽기, 쇼퍼 이름·전화번호) 뒤 41개 클래스 403개 모두 통과(로컬 Mac, 2분 10초). 같은 날 쇼퍼 보강(끝난 주문의 고객 정보 가리기, 담당 확인 뒤에 잠금, 주문 목록 나눠 읽기) 뒤 44개 클래스 425개 모두 통과(로컬 Mac, 2분 26초). 같은 날 소분 방 보강(자격 확인 뒤에 잠금, 방 목록 나눠 주기, 참여할 때 본 금액 확인과 품목 개수 상한)과 운영에서 Swagger 끄기 뒤 49개 클래스 448개 모두 통과(로컬 Mac, 2분 49초). 2026-12-29 계정·회원권 보강(올린 사진 다시 만들기, 요청 본문 상한, 배송지 글자 검사, 관리자 세션 다시 확인, 회원권 갱신·승인 취소, 회원 탈퇴·내 정보 수정) 뒤 71개 클래스 736개 모두 통과(로컬 Mac, 4분 20초). 2026-12-30 후기·장바구니·찜·알림 보강(후기 본문 검사와 쓰기·고치기 기한, 요약 호출 상한, 후기 신고와 관리자 삭제, 장바구니·찜의 탈퇴 경합과 한도 안내, 푸시 대기열·타임아웃, 알림 보관 기간) 뒤 93개 클래스 905개 모두 통과(로컬 Mac, 4분 54초). 같은 날 테스트 DB 를 컨텍스트마다 컨테이너로 띄우던 것을 컨테이너 하나의 복제 DB 로 바꾼 뒤 94개 클래스 909개 모두 통과(로컬 Mac, 1분 10초). 2026-12-31 주문 상태 알림 문구를 `OrderStatusNotice` 로 옮긴 뒤 103개 클래스 947개 모두 통과(`./mvnw test`, Testcontainers MySQL 8.4, 2분 22초).

| 종류 | 테스트 | 내용 |
|---|---|---|
| 단위 | `OrderStateMachineTest`, `OrderStatusNoticeTest`, `PriceCalculatorTest`, `RefundCalculatorTest`, `DeliveryRangeCheckerTest`, `StampGradeTest` | 상태 전이, 상태별 고객 알림 문구, 금액·환불, 20km 경계, 등급 경계 |
| 단위 | `DeliveryProgressTest` | 배달 현황: 방금 받은 위치로 놓기, 위치가 없을 때 시간으로 추정, 앞 배송지를 마친 뒤 다시 추정, 가까운 이웃의 최소 구간 |
| 단위 | `DeliveryScheduleTest`, `SplitRoomScheduleTest`, `SplitUnitPriceTest` | 일반 주문의 배송 날짜와 시간, 소분 방의 배송일·모집 마감·자동 취소 시각, 개당 가격 올림 |
| 단위 | `NicknameTest`, `PasswordResetStoreTest`, `JwtProviderTest`, `LoginUserArgumentResolverTest`, `GlobalExceptionHandlerTest` | 비속어, 인증번호 만료·요청 제한, 토큰과 토큰 버전, 인증 해석(`@LoginUser` 를 빠뜨린 경우, 개발용 헤더 경고 로그 포함), 오류 응답(`Accept` 헤더, multipart, 파라미터 제약) |
| 단위 | `LoginAttemptLimiterTest`, `VerificationCodeSenderConfigTest`, `AdminAccountInitializerTest` | 로그인 시도 제한(10분에 5번, 주소·회원별), 메일 계정과 로그 설정에 따라 뜨는 인증번호 발송 구현, 서버가 뜰 때 관리자 계정을 만드는 조건 |
| 단위 | `ChatCompletionsReviewSummaryClientTest`, `CatalogServiceImplTest` | A02 응답 파싱·검사, 태그 나누기와 버전이 같은 동안 상품을 한 번만 읽는 것 |
| 단위 | `ProductSearchRuleTest`, `ProductPageRuleTest`, `PageResponseDtoTest`, `FeatureBoundaryTest` | 검색어 다듬기·길이 세기·LIKE 특수 문자 이스케이프, 페이지 요청 범위, 페이지 응답의 `last`(페이지 번호가 int 최댓값이어도 넘치지 않는 것), 기능 패키지가 다른 기능의 mapper·Impl 에 기대지 않는지, 컨트롤러가 매퍼를 부르지 않는지, `notification` 이 `order` 패키지에 기대지 않는지 |
| 단위 | `ReviewWindowTest`, `ReviewContentTest`, `ReviewSummaryRuleTest`, `SummaryCircuitBreakerTest`, `PlainMultilineTextValidatorTest`, `ReviewSummaryServiceImplTest` | 후기 쓰기·고치기 기한의 경계(마지막 날 23:59, 다음 날 0시), 본문 줄 정리와 줄 수, 요약을 다시 만드는 때와 재시도 간격, 연속 실패 차단기, 여러 줄 글자 칸 검사, 요약 상태를 읽지 못해도 상품 상세가 답하는 것 |
| 단위 | `ReviewReportReasonTest`, `ReviewRemovalNoticeTest` | 후기 신고 사유와 설명 검사(기타는 필수, 200자), 후기 삭제 알림 본문 길이 |
| 통합 | `AuthApiIntegrationTest`, `ProfileImageApiIntegrationTest`, `OrderApiIntegrationTest`, `ShopperOrderApiIntegrationTest`, `ShopperSettlementApiIntegrationTest`, `ProductApiIntegrationTest`, `CatalogApiIntegrationTest`, `ReviewApiIntegrationTest`, `ReviewSummaryIntegrationTest`, `NotificationApiIntegrationTest`, `MembershipAdminIntegrationTest`, `WishlistApiIntegrationTest`, `CartApiIntegrationTest`, `AddressApiIntegrationTest`, `ServerApplicationTests` | 실제 MySQL + `MockMvcTester` 로 API 흐름(동시 수락, 전 품목 품절, 커밋 뒤 FCM, 관리자 승인·반려, 찜의 중복 요청·고객별 분리, 장바구니의 고객별 분리·최종 수량 등) |
| 통합 | `OrderDeliveryApiIntegrationTest`, `SplitRoomApiIntegrationTest`, `ShopperSplitRoomApiIntegrationTest`, `SplitRoomFlowIntegrationTest` | 일반 주문의 배송 시간, 소분 방의 참여·수정·나가기·자동 취소, 쇼퍼의 방 단위 처리, 방 만들기부터 배달 완료까지. 동시에 참여, 동시에 수락, 수락과 자동 취소가 겹치는 경우도 본다 |
| 통합 | `ShopperCustomerInfoApiIntegrationTest`, `ShopperOrderLockIntegrationTest`, `ShopperOrderListPagingIntegrationTest` | 쇼퍼에게 주는 고객 정보(수락 전·진행 중·완료·취소, 소분 방의 배송지별), 담당이 아닌 쇼퍼의 동작이 잠긴 주문·방을 기다리지 않고 403 으로 끝나는 것, 쇼퍼 주문 목록 나눠 읽기(`size`·`afterId`·`beforeId`, 진행 중인 주문이 첫 응답에 모두 있는 것) |
| 통합 | `SplitRoomLockIntegrationTest`, `SplitRoomListPagingIntegrationTest`, `SplitRoomRequestCheckApiIntegrationTest` | 방장도 참여자도 아닌 고객의 삭제·나가기·수량 수정이 잠긴 방을 기다리지 않고 끝나는 것(자격이 있으면 기다렸다가 처리), 방 목록 나눠 읽기(`size`·`afterStatus`·`afterId`, 내 방이 첫 응답에 모두 있는 것, 읽는 사이 방이 다 차도 건너뛰지 않는 것), 참여할 때 본 금액 비교(`ORDER_AMOUNT_CHANGED`)와 품목 개수 상한 |
| 통합 | `ReviewReportApiIntegrationTest`, `ReviewReportAdminIntegrationTest` | 후기 신고(같은 글 한 번만, 내 글 금지, 하루 상한, 동시에 보낸 신고), 관리자 웹의 신고된 후기 목록·삭제·기각(평점 다시 계산, 삭제 기록과 작성자 알림, 탈퇴한 회원의 글, CSRF·세션 없는 요청 거절, 글이 HTML 로 해석되지 않는 것) |
| 통합 | `SwaggerDisabledIntegrationTest`, `SwaggerLocalIntegrationTest` | 기본 설정에서 Swagger 화면과 `/v3/api-docs` 가 404 이고 API 는 그대로인 것, 두 설정을 켜면 열리는 것과 `application-local.properties` 가 켜 두는 것 |
| 통합 | `OrderDeliveryProgressApiIntegrationTest` | 쇼퍼 위치 받기(배송 중에만 기억, 잘못된 좌표·고객 거절)와 주문 상세의 배달 현황(일반 주문, 소분 주문에서 먼저 들를 남은 배송지 수와 다른 고객 정보가 없는 것, 취소된 주문 제외, 다른 상태에서는 null) |
| 통합 | `AdminSessionCookieIntegrationTest` | 실제 Tomcat 에 관리자 로그인을 보내 세션 쿠키 속성과 이동 주소, `X-Forwarded-For` 의 접속 주소마다 세는 로그인 시도 제한, 서버가 뜰 때 설정으로 만든 관리자 계정 확인 |
| 단위 | `ImageReencoderTest`, `ImageReencoderLimitTest`, `PlainTextValidatorTest` | 올린 사진을 다시 만드는 도구(JPEG·PNG 만 받기, 방향 세우기, 긴 변 줄이기, 화소·한 변 상한, 동시에 여는 수와 자리가 없을 때의 `SERVER_BUSY`), 한 줄 글자 칸 검사(줄바꿈·보이지 않는 글자 거절) |
| 단위 | `MembershipStateTest`, `MembershipRevokeNoticeTest`, `NicknameCharacterRuleTest`, `WithdrawnMemberTest`, `FindEmailAttemptLimiterTest` | 회원권 상태 규칙(만료 전 갱신, 승인 취소 예정과 효력), 승인 취소 알림 본문이 255자 안에 드는 것, 닉네임에 쓸 수 있는 글자, 탈퇴한 회원 행에 남기는 값, 아이디 찾기 횟수 제한 |
| 통합 | `RequestBodyLimitIntegrationTest`, `AddressInputIntegrationTest`, `AdminAccountIsolationIntegrationTest` | 실제 Tomcat 으로 본문 상한·로그인 확인 뒤에 읽는 multipart·응답 헤더, 배송지·주문·소분 참여의 글자 검사와 받는 사람 칸이 빠진 것, 관리자 세션을 요청마다 다시 확인하는 것과 앱 인증이 관리자 계정을 없는 계정처럼 답하는 것 |
| 통합 | `DoorPhotoIntegrationTest`, `DoorPhotoBeforeTransactionIntegrationTest`, `ProfileImageReencodeIntegrationTest`, `MembershipSubmitLimitIntegrationTest`, `MembershipSubmitLockIntegrationTest` | 문 앞 사진·프로필 사진·회원권 사진을 JPEG 로 다시 만들어 저장하는 것, 사진이 아닌 파일 거절, 사진을 여는 동안 DB 연결과 행 잠금을 쥐지 않는 것, 회원권 심사 대기 상한과 관리자 대기 목록 나누기, 롤백 뒤 파일이 남지 않는 것과 남은 사진 정리 |
| 통합 | `MembershipRenewalRevokeIntegrationTest`, `WithdrawalApiIntegrationTest`, `WithdrawalMembershipIntegrationTest`, `MemberUpdateApiIntegrationTest`, `FindEmailLimitIntegrationTest`, `MemberFcmTokenLockIntegrationTest` | 회원권 갱신(만료일 이어 가기)과 승인 취소(대비 기간, 효력, 되돌리기), 회원 탈퇴(지워지는 것과 남는 것, 막히는 경우, 탈퇴와 겹친 주문), 탈퇴하는 쇼퍼의 심사 대기 건 닫기와 승인 목록에서 빠지는 것, 이름·휴대폰 번호 수정, 아이디 찾기 횟수 제한, FCM 토큰 등록이 다른 회원의 행을 잠그지 않는 것 |
| 통합 | `CartLimitIntegrationTest`, `CartWishlistLockOrderIntegrationTest`, `CartWishlistWithdrawalIntegrationTest`, `OrderClearsCartIntegrationTest`, `WishlistVisibilityIntegrationTest` | 장바구니 100가지 상한과 견적·주문의 가짓수·금액 상한 코드, 배달 완료와 겹친 장바구니 담기·찜하기가 교착 없이 끝나는 것, 탈퇴와 겹친 담기·찜하기가 행을 남기지 않는 것, 주문한 상품만 장바구니에서 빠지는 것(거절된 주문·다시 보낸 주문·소분 주문은 그대로), 푸드코트로 바뀐 상품이 찜 목록에서 빠지는 것 |
| 단위 | `PushQueuePolicyTest`, `NotificationRetentionTest`, `FcmErrorResponseTest`, `FcmDispatcherTest`, `HttpV1FcmSenderTest`, `NotificationCleanupSchedulerTest` | 푸시 대기열에 넣는 기준과 버리는 기준, 알림 보관 기간, FCM 오류 응답을 다시 보낼 것·거절·죽은 토큰으로 나누기, 발송기(다시 보내기, 버린 건수 세기, 서버가 내려갈 때), 가짜 FCM 서버로 본 타임아웃과 오류 응답, 나눠 지우기 |
| 통합 | `TestMySqlCloneTest` | 컨텍스트가 받는 복제 DB 가 초기화 스크립트로 만든 원본과 같은 것(테이블 정의와 다음 번호, 모든 테이블의 행, 글자 집합), 복제본에 쓴 것이 원본과 다른 복제본에 보이지 않는 것. Spring 없이 MySQL 만 쓴다 |
| 통합 | `CatalogSnapshotCacheIntegrationTest`, `StoreApiIntegrationTest`, `TomcatErrorResponseIntegrationTest` | 버전이 같으면 상품이 바뀌어도 둔 스냅샷을 주고 버전이 오르거나 내리면 새로 만드는 것, 버전이 바뀌는 동안 동시에 받아도 버전과 내용이 맞는 것, 매장 목록(id 순, 반경 값은 응답에 없음), 실제 Tomcat 에 주소·헤더가 8KB 를 넘는 요청과 깨진 요청 줄을 보내 JSON 오류 본문을 받는 것. 검색어(`%`·`_`·`\`·`'` 를 글자 그대로 찾기, 50자 경계)는 `ProductApiIntegrationTest` 에 있다 |
| 통합 | `FcmBacklogIntegrationTest` | FCM 이 응답하지 않아 대기열이 찼을 때 주문 요청이 멈추지 않고 DB 연결을 쥐지 않는 것, 넘친 알림과 절반을 넘긴 뒤의 신호를 버리는 것 |

- 테스트 이름은 한글 메서드 이름이다(예: `접수_상태면_취소되고_배정_후에는_ORDER_NOT_CANCELABLE이다`).
- 외부 호출 대체: FCM·메일은 `@MockitoBean`, AI API 는 가짜 `ReviewSummaryClient`. `src/test/resources/config/application.properties` 가 실제 키를 비운다. PC 의 관리자 계정 환경 변수는 `pom.xml` 의 surefire 설정이 테스트에서 뺀다.
- 통합 테스트의 로그인 사용자는 개발용 헤더(`X-User-Id`, `X-User-Role`)로 넣는다.
- 날짜에 따라 결과가 바뀌는 테스트는 `TestClockConfig` 로 시계를 2026-12-22(화) 10시에 멈춘다.
- **테스트 DB**: MySQL 컨테이너는 테스트 JVM 에 하나만 뜬다(`TestMySql`). 뜰 때 스키마와 시드로 원본 DB `bigcart` 를 만들고 `mysqldump` 로 한 번 떠 둔다. 통합 테스트의 Spring 컨텍스트는 `MySqlTestcontainersConfig` 를 `@Import` 하면 그 파일로 만든 새 DB(`bigcart_t1`, `bigcart_t2` …)를 하나씩 받고, 컨텍스트가 닫히면 그 DB 는 지워진다. 테스트 클래스 대부분이 자기 컨텍스트를 쓰므로 전처럼 방금 시드한 DB 에서 시작하고 다른 클래스가 바꾼 데이터를 보지 않는다. 2026-12-30 까지는 컨텍스트마다 컨테이너를 새로 띄워서(약 50번) 테스트 시간의 80% 가 거기에 들었다.
  - 풀을 거치지 않는 연결이나 root 연결이 필요한 테스트는 `TestDatabase` 빈을 주입받는다(`newDataSource()`, `rootDataSource()`). 원본 DB `bigcart` 에는 연결하지 않는다.
  - 컨텍스트 캐시는 1개다(`src/test/resources/spring.properties`). 그래서 테스트가 도는 동안 MySQL 에 붙어 있는 컨텍스트는 하나뿐이고, 잠금 대기를 서버 전체에서 세는 테스트(`performance_schema.data_lock_waits` 등)가 여기에 기댄다. 캐시를 늘리거나 테스트를 병렬로 돌리려면 이 테스트들을 먼저 고쳐야 한다.
  - MySQL 데이터 폴더는 메모리(tmpfs)에 둔다. 테스트 한 번에 300MB 쯤 쓴다.
  - 설정이 같은 클래스가 이어서 돌면 컨텍스트와 DB 를 함께 쓴다(전에도 그랬다). 클래스 안의 테스트끼리도 DB 를 함께 쓰므로, 테스트는 자기가 만든 행만 보고 판단한다.

---

## 18. 남은 TODO와 알려진 문제

코드에서 `TODO` 로 검색한다 (2026-12-24 기준).

- 응답의 `receiveType`·`lockerName`: 지금 앱은 읽지 않지만, 이미 설치된 옛 앱이 필수로 읽을 수 있어 그대로 준다. 옛 앱이 없어지면 서버 응답에서도 지운다.
- 앱이 모두 배송 날짜와 시간을 보내게 되면 필수로 바꾸기 (`CreateOrderRequestDto`). 지금 앱 주문서는 둘 다 보내지만, 서버·테스트·스키마는 둘 다 없는 옛 요청을 아직 받는다.
- 소분 방의 상품 상한 5개는 임시값이다 (`CreateSplitRoomRequestDto`).
- FCM 타임아웃·다시 보내기·죽은 토큰 정리(SCRUM-72, SCRUM-86)는 2026-12-30 에 넣었지만 실제 FCM 으로는 확인하지 못했다. 오류 응답의 모양은 공식 문서를 따랐다(`FcmErrorResponse`). 키를 넣은 서버에서 지워진 토큰으로 한 번 보내 확인한다.
- 담음 신호(`refreshOrder`)를 보통 우선순위로 옮길지 정하기 (`NotificationServiceImpl`).
- `PageResponseDto` 를 `global` 로 옮기기.
- `ErrorCode` 에 "앱 ApiErrorCode 에 추가를 요청한다" TODO 주석이 남아 있다. 앱에 반영됐는지 확인하고 지운다.

알려진 문제. 고친 문제의 전후 비교는 `portfolio/server/` 에 있다.

| 문제 | 위치 | 영향 | Jira |
|---|---|---|---|
| 푸시는 서버 메모리의 대기열에만 있다 | `FcmDispatcher` | FCM 이 오래 느리거나 서버가 내려가면 대기열에서 버린 푸시는 다시 보내지 않는다(알림함에는 남는다). 버린 건수는 1분마다 로그에 찍힌다 | — |
| 푸시 토큰 칸이 255자다 | `users.fcm_token` | 그보다 긴 토큰은 등록할 수 없다(400). FCM 문서는 토큰 길이를 정해 두지 않았다. 토큰을 기기 단위 표로 옮길 때 함께 본다 | — |
| 중복 상수, 지난 주석, 끝난 TODO, 안 쓰는 값 | 여러 곳 | 동작 영향 없음 | SCRUM-80 |
| 쇼퍼 위치, 비밀번호 재설정 인증번호, 로그인 시도 횟수를 서버 메모리에 둔다 | `ShopperLocationServiceImpl`, `PasswordResetStore`, `LoginAttemptLimiter` | 서버를 여러 대로 늘리면 서로 못 본다. 서버를 다시 켜면 횟수가 지워진다 | — |
| 로그인 시도 제한이 회원과 접속 주소 한 쌍 단위다 | `LoginAttemptLimiter` | 주소를 바꿔 가며 시도하면 주소마다 5번씩 더 해 볼 수 있다 | — |
| 회원 탈퇴와 같은 순간에 들어온 회원권 제출이 심사 대기로 남을 수 있다 | `MembershipServiceImpl.submit` | 제출이 회원 행을 잠근 뒤에 탈퇴 여부를 다시 보지 않는다(주문·배송지는 다시 본다). 로그인 확인을 지난 직후에 탈퇴가 끝난 경우뿐이고, 관리자가 그 건을 반려하면 사진이 지워진다 | — |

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
- 필수: `label`(20자), `zonecode`(숫자 5자리), `roadAddress`(150자). 선택: `detail`(100자). 어긋나면 400 `INVALID_INPUT`. 도로명과 상세를 공백으로 이어도 주문 주소 255자에 들어간다.
- 글자 칸(`label`·`roadAddress`·`detail`)은 쇼퍼 화면까지 그대로 가므로 줄바꿈 같은 제어 문자와 보이지 않는 서식 문자를 받지 않고, 값이 있으면 보이는 글자가 하나는 있어야 한다(`@PlainText`). 주문과 소분 참여의 `address`·`requestNote` 도 같은 검사를 한다.
- 받는 사람 이름·전화번호는 받지 않는다(2026-12-29 에 뺐다. 앱이 보낸 적이 없고 쇼퍼 화면에도 쓰이지 않았다). 옛 앱이 두 칸을 보내도 요청은 받고 값만 버린다. 운영 DB 의 컬럼은 새 서버를 배포한 **뒤에** `db-migration/2026-12-29_user_address_drop_recipient.sql` 로 지운다.
- 추가·삭제·기본 지정은 회원 행을 잠그고 처리해서, 동시에 추가해도 10개를 넘지 않는다. 기본 배송지가 둘이 되는 것은 DB 도 막는다.
- 운영 DB 에는 `db-migration/2026-12-22_user_address.sql` 을 먼저 실행한다(14장).
