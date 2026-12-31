# BigCart — 코딩 에이전트 작업 규칙

회원권 없는 고객이 앱으로 주문하면 인증 쇼퍼가 창고형 매장(코스트코 대구점·대구혁신도시점)에서 대신 장을 봐 문 앞까지 배송하는 O2O 장보기 대행 앱. SSAFY 최종 관통 PJT, 2026.12.11 ~ 12.24, 2인 팀(A 국가희, B 박도형). 2026-12-24 에 저장소를 GitHub(`dohyeongpark/BigCart`)로 옮겼다.

- 요구사항 번호(A01, F06, S03 등)로 지시하면 명세서의 해당 항목을 먼저 읽고 작업한다.
- 미확정 사항은 지어내지 말고 `TODO:` 로 남긴다.

| 볼 것 | 문서 |
|---|---|
| 요구사항, API 경로, 오류 코드, 주문 상태, 금액 규칙 | `docs/BigCart 개발 명세서.md` (3장 요구사항, 9장 API·오류 코드) |
| 요청·응답 필드 | 로컬 서버의 Swagger(`http://localhost:8080/swagger-ui/index.html`, 운영 서버에서는 꺼져 있다), 서버 `…Dto`, 앱 `core/network/dto` |
| 서버 구조·설정·테스트 | `docs/BigCart 서버 구조.md` |
| 테이블·ERD·시연 계정 | `docs/BigCart DB 설계.md` (컬럼은 `server/src/main/resources/db/migration/`) |
| 앱 파일 위치 | `docs/code-overview.md` |
| 소분 구매 규칙 | `docs/BigCart 소분 구매 서버 작업.md` |
| 배포·운영 서버 | `docs/BigCart 서버 배포.md` |
| A01 검색·선택 설계, 모델 비교 | `docs/ai/A01_RAG_design.md`, `docs/ai/AI_model_analysis.md` |
| 새 PC 세팅, 폰에 AI 모델 넣기 | `docs/BigCart 다른 PC 테스트 세팅.md` |

`docs/archive/` 는 개발 중에 쓴 역할 분담·요청 문서다. 지난 기록으로만 본다.

## 역할 분담 (2026-12-11 확정, 12-13 변경: 앱 기능도 A, 12-25 변경: B 도 앱 수정)

작업을 시작하기 전에 지금 누구의 작업인지(A/B) 확인한다.

**A — 국가희: Android 앱(화면 + 버튼 동작·기기 기능) + A01**
- `customer/`, `shopper/`, `ai/` 의 화면과 동작, `core/` 앱 뼈대(네비게이션, 디자인 시스템, DTO·Retrofit 인터페이스, `apiCall`), Remote·가짜 Repository, 카메라·갤러리·위치·전화 같은 기기 기능과 권한.
- A01 온디바이스 AI 장보기 하네스(아래 A01 규칙), A03 영수증 인식(기기에서 읽고 대조).

**B — 박도형: 서버 + 앱 일부**
- `server/` 전체: 금액 계산·주문 상태 전이, A02(후기 요약), A03 숫자 기록, 관리자 웹, 배포.
- 12-21 부터 앱도 함께 고쳤다(소분 구매 화면, 하단 탭 바, 프로필 사진, 배달 현황 막대).

**공통**
- 2026-12-25 변경(박도형): B 의 작업에서는 앱 영역도 직접 고친다. A 의 작업에서 서버를 바꿔야 하면 고치지 않고 변경 제안을 남긴다.
- 금액과 주문 상태는 서버만 정한다. 앱은 서버가 준 값을 **표시만** 한다(주문서 금액은 `POST /api/orders/quote` 응답, 쇼퍼 동작 뒤에는 서버가 돌려준 주문을 다시 표시). 예외로 A03 영수증 대조는 기기에서 하고, 서버는 그 숫자(`matchedCount`·`recognizedTotal`·`itemPrices`)를 기록만 한다(결제·환불 계산에 쓰지 않는다).
- API 경로·요청·응답·오류 코드는 서버(`…Dto`, `ErrorCode`)와 앱 `core/network`(Retrofit 인터페이스·DTO·`ApiErrorCode`)가 같아야 한다. 다르면 앱 쪽을 고치고, 서버 API 를 바꿀 때는 앱과 명세서 9장 표를 같이 맞춘다.
- 앱 코드에서 서버 API 가 없거나 서버 판단이 필요한 자리는 `// TODO(B-서버): <무엇>` 을 단다. API 경로를 추정했으면 `TODO(명세 9장)` 도 함께 단다.
- 기능 하나를 A의 앱 이슈와 B의 서버 이슈로 나눠 관리한다.

## 저장소 구조

```
android/   Kotlin 앱 (Android Studio 에서 이 폴더를 연다)
  app/       Application, MainActivity, 시작 화면, 전체 NavHost(자동 로그인·role 분기)
  core/      navigation(Routes), designsystem, network(api·dto·ApiResult), datastore(TokenStore), fcm, model, util(NameMasker)
  customer/  고객 화면 ui/ + data/{fake,remote,repository,cart,groupbuy,location} + di/RepositoryModule
  shopper/   쇼퍼 화면 ui/ + data/{fake,remote,repository} + device/(위치·지오펜스·카메라·ML Kit) + receipt/(A03) + membership/(회원권 카드) + di/ShopperRepositoryModule
  ai/        A01 harness/(순수 Kotlin), data/(Room catalog_cache), engine/(LiteRT-LM), ui/
server/    Spring Boot 4.2(Java 21) + MyBatis + Flyway + 관리자 웹(Thymeleaf), db-seed/(시드 SQL, 로컬·테스트 DB 에만 자동으로 들어감), db-archive/(예전 스키마·수동 마이그레이션 보관), db-demo/(시연 데이터)
docs/      문서(위 표), prompts/(생성형 AI 프롬프트 원문, 제출물), figma/(시안 PNG), archive/
portfolio/ 고친 것의 전후 비교 기록(ai·app·server)
scripts/   mock_gps.py(폰 GPS 를 매장 좌표로 바꾸기), seed/(상품·후기 시드 만들기)
.github/workflows/server.yml  서버 테스트·자동 배포
```

의존 방향: `app → customer → ai → core`, `app → shopper → core`. 역방향 의존을 만들지 않는다.

## Android UI 규칙

- Kotlin, Jetpack Compose **Material 3**, MVVM, Coroutines/Flow, Hilt, Retrofit2, Room, Navigation, DataStore.
- 디자인 기준: Figma `qPeFxeC0zpyrEPQokUEX5q`("BigCart — Android")의 Design System 페이지 토큰·컴포넌트. 내보낸 시안 PNG 는 `docs/figma/`(소분 구매·배송 시간 시안은 `update/`), 코드 화면과의 비교는 `docs/ui-compare/` 에 있다. Figma에 없는 화면은 기획서 PDF(저장소에 없음) 화면(①~⑥) 배치를 따른다.
- 색·간격·라운드·글자는 `core/designsystem` 의 `BcColor`·`BcSpace`·`BcRadius`·`BcType` 만 쓴다. 하드코딩한 `Color(0x...)`·`dp` 숫자를 화면에 새로 넣지 않는다. 필요한 토큰이 없으면 designsystem 에 먼저 추가한다.
- 공통 컴포넌트(`BcButton`, `BcChip`, `StatusBadge`, `OrderStepper`, `ItemRow` 등)가 있으면 재사용한다.
- 화면마다 `@Preview` 를 두고, 로딩·빈 목록·오류 상태도 보이게 한다.
- 다른 사람의 이름은 가려서 보여 준다. 서버가 표시 이름(닉네임, 없으면 가린 실명)으로 주는 값(쇼퍼가 보는 `customerName`, 주문 상세의 `shopperName`, 상품 상세의 후기 작성자)은 그대로 쓰고, 실명으로 오는 값(회원권 카드에서 읽은 이름)은 `NameMasker.mask` 를 거친다. 쇼퍼 마이 탭의 내 이름은 가리지 않는다(SCRUM-83).
- Repository 는 2026-12-17 부터 `Remote*` 에 묶여 있다. 가짜↔실제 교체는 `RepositoryModule.kt` / `ShopperRepositoryModule.kt` 의 `@Binds` 만 바꾼다. Repository 인터페이스는 명세서 9장 API 와 1:1 로 둔다.

## Kotlin 주의점 (실제로 겪은 것)

- KDoc·블록 주석 안에 `/*` 글자를 쓰지 않는다(예: `color/*`, `api/*`). Kotlin 은 블록 주석이 중첩돼서 주석이 닫히지 않고 파일 전체가 깨진다. 경로는 `color 아래 파일`처럼 풀어 쓴다.
- 클라우드 환경은 `dl.google.com` 이 막혀 Android 빌드가 안 된다. 거기서는 순수 Kotlin 로직만 JVM 테스트하고, 전체 빌드는 PC의 Android Studio 에서 확인했다고 적기 전까지 "확인 필요"로 보고한다.

## A01 온디바이스 AI 장보기 — 반드시 지킬 규칙

엔진은 온디바이스 LiteRT-LM(`ai/engine/LiteRtLmEngine`, 기본 모델 `gemma-4-E2B-it.litertlm`)이다. 2026-12-16 에 클라우드(SSAFY GMS) 엔진과 키를 없앴고, 대화는 기기 밖으로 나가지 않는다. 모델 파일은 APK 와 저장소에 넣지 않고 기기의 앱 외부 파일 폴더 `llm`(`/sdcard/Android/data/com.bigcart.app/files/llm/`)에 둔다.

처리 순서(`ShoppingAgent`, v0.6): 카탈로그 동기화 → 입력 가드 → 모델 1회로 의도·찾을 상품 정리(못 하면 규칙 사전) → 잡담·질문이면 검사한 답변으로 끝, 추천이면 슬롯별 키워드 검색 → 후보표(최대 20행)에서 모델 1회 선택 → **출력 검증** → 사용자 확인 → 후속 요청("다른 거", "더 저렴하게", "과일 추가") → 실패 처리. 자세한 내용은 명세서 4장 A01.

- 대화 내용과 주문 이력은 **절대 서버로 보내지 않는다.** A01이 서버에 기대는 것은 `GET /api/catalog?version=` 하나뿐(Room `catalog_cache`에 캐시, 304면 스킵).
- 입력 가드(`InputGuard`): 200자 제한, 프롬프트 주입·장보기 무관 요청 거절, 뜻을 알 수 없는 말은 되묻기, 예산·기간·인원은 정규식으로 먼저 추출.
- 모델은 후보표의 번호만 고른다. 상품 id·이름·가격은 하네스가 카탈로그에서 채운다.
- 출력 검증(`OutputValidator`): 카탈로그에 없는 ID 제거, 이름·가격은 카탈로그 값으로 덮어씀(모델이 만든 숫자는 표시 금지), 예산 초과 시 마지막 후보부터 제거. 모델이 쓴 이유·답변 문장은 `ModelTextGuard` 가 숫자·가격·약속 문구를 걸러 낸다.
- 고객이 말한 알레르기 재료는 새 대화를 시작할 때까지 모든 추천에서 뺀다(`AllergyGuard`). "고기는 빼고" 같은 말도 기억한다(`AvoidedGoods`).
- 형식 오류는 재시도, 3회 실패 시 규칙 기반 추천(`RuleBasedRecommender`: 슬롯마다 하나씩 돌아가며 예산 안에서 고르고, 관련 상품이 없으면 비워 둔다)으로 대체. 모델 파일이 없어도 규칙 기반으로 동작해야 한다.
- 추론은 메인 스레드를 막지 않고 생성 중 표시. 비행기 모드에서도 동작해야 한다.
- 화면 문구: "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요" (`ShoppingAgent.PRIVACY_NOTICE`)
- **출력 검증·입력 가드는 AI로 대충 생성하지 말고 단위 테스트를 함께 작성한다.**
- 프롬프트(`PromptBuilder`)를 바꾸면 `docs/prompts/A01_AI_장보기_선택.md` 도 같이 고치고, 고정 요청 20개(`ai/src/test/resources/eval_requests_v1.txt`, `EvalRequestsTest`) 결과를 기록한다. 대화 테스트 66개 기록은 `portfolio/ai/2026-12-23-a01-dialogue-test.md`.

## 서버 규칙 (`server/`)

Java 21 · Spring Boot 4.2 · MyBatis(XML 매퍼) · MySQL 8.4. 패키지는 `com.bigcart.server.<기능>`.

- 계층: `controller → service(인터페이스 + …ServiceImpl) → mapper(인터페이스 + resources/mapper/<기능>/…Mapper.xml)`. 다른 기능은 그 기능의 서비스 인터페이스로 부른다. SQL 은 매퍼 XML 에만 둔다.
- 요청·응답·DB 행 클래스는 모두 `…Dto`(DB 행은 `…RowDto`).
- 상태 전이·금액·환불·배달 거리·등급 규칙은 각 기능 `domain/` 의 순수 Java 클래스에 두고 Spring·DB 없이 단위 테스트한다.
- 로그인이 필요한 API 는 컨트롤러가 `@LoginUser AuthUser user` 를 받는다(Spring Security 필터 체인 없음). 역할은 서비스에서 `user.requireRole(Role.CUSTOMER)` 로 검사한다.
- 오류는 `BusinessException(ErrorCode)` 만 던진다. 응답은 항상 `{"code": …, "message": …}`. `ErrorCode` 를 더하면 앱 `ApiErrorCode` 와 명세서 9장 표에도 더한다.
- 주문 상태를 바꿀 때: 주문 행 잠금(`FOR UPDATE OF o`) + UPDATE 의 `WHERE status = 이전 상태`, `order_status_history` 한 줄, FCM 은 커밋 뒤에 보낸다.
- 스키마 기준은 Flyway(`src/main/resources/db/migration/`). 바꾸려면 `V<다음번호>__설명.sql` 을 새로 추가한다. 서버가 뜰 때 자동 적용되고, 이미 적용된 파일은 고치지 않는다. 예전 `01_schema.sql` 과 `db-migration/` 은 `db-archive/` 에 보관만 한다.
- 외부 키(FCM, 메일, AI API)가 비어도 돌아야 한다. 비면 로그만 남기거나 요약 카드를 뺀다.
- 테스트: 메서드 이름은 한글(`접수_상태에서만_고객이_취소할_수_있다`). 통합 테스트는 Testcontainers MySQL + `MockMvcTester`, 로그인 사용자는 `X-User-Id`·`X-User-Role` 헤더, 날짜에 따라 달라지는 테스트는 `TestClockConfig`.

## 도메인 요약 (앱이 알아야 할 것)

- 주문 상태: `PLACED → ASSIGNED → SHOPPING → PAID → DELIVERING → COMPLETED`, 취소 `CANCELED`. 6단계 진행 바는 서버 `status` 를 그대로 표시.
- 품목 상태: `PENDING / PICKED / SOLD_OUT`. 품절은 대체 없이 차액 환불, 전 품목 품절 시 서버가 자동 취소.
- 고객 취소는 `PLACED` 에서만 → 그 외 상태에선 취소 버튼 숨김.
- 수령 방식: 문 앞 배송 하나뿐(픽업존 없음). 선택 매장에서 직선 20km 이내만 주문 가능. 판정은 서버 견적의 `deliveryAvailable`·`deliveryUnavailableReason` 이고, 범위 밖이면 주문 버튼 비활성화+사유.
- 장바구니는 서버(`/api/cart`)가 기준이다. 기기 Room `cart_item` 은 회원별 사본이고, 연결이 안 될 때 바꾼 것은 `dirty` 로 남겼다가 다시 보낸다.
- 찜은 아직 앱 메모리에만 있다(`customer/data/Wishlist.kt`). 서버 `/api/wishlist` 는 있지만 앱이 부르지 않는다.
- 소분 구매(묶음 상품을 여러 고객이 낱개로 나눠 사는 방)는 코드 이름이 서로 다르다: 서버 `splitroom`, 고객 앱 `groupbuy`(`GroupBuyRepository`), 쇼퍼 앱 `SplitDeliveryRepository`.
- 화면 갱신: 주문 상세가 열려 있을 때 FCM 데이터 메시지를 받으면 재조회, 화면 재진입 시에도 재조회. 고객 주문 상세(수령 완료·취소면 멈춤, SCRUM-95)와 소분 구매 탭·소분 주문 화면은 화면이 보이는 동안 10초마다도 재조회한다.
- 쇼퍼: 장보기 시작은 매장 반경 200m 안에서만 되고 서버가 좌표를 검증한다(`NOT_AT_STORE`). 배송 중에는 10초마다 위치를 서버로 보낸다.
- 로그인 응답의 `role`(CUSTOMER/SHOPPER)과 `approved` 로 홈 분기. 승인 전 쇼퍼는 "인증 대기 중" 화면.
- 인증 헤더 `Authorization: Bearer {JWT}`. 오류 코드는 명세서 9장 표(EMAIL_DUPLICATED 등)를 그대로 매핑(`ApiErrorCode`).

## Git·Jira

- 원격은 GitHub `dohyeongpark/BigCart`, 기본 브랜치 `master`. `master` 에 `server/` 변경을 푸시하면 GitHub Actions 가 테스트한 뒤 운영 서버에 자동 배포한다(`.github/workflows/server.yml`, 저장소 변수 `DEPLOY_ENABLED` 가 `true` 일 때). `.gitlab-ci.yml` 과 `server/ci-test.sh` 는 GitLab 때 쓰던 파일이다.
- 브랜치: `feature/짧은-설명`, Jira 이슈가 있으면 `feature/SCRUM-12-짧은-설명`. PR 은 작게. 문서만 고치는 작은 변경은 `master` 에 바로 커밋해 왔다.
- 커밋: `feat: 설명`, Jira 이슈가 있으면 `SCRUM-12 feat: 설명` (`feat`·`fix`·`refactor`·`docs`·`test`·`chore`). 설명은 한글로 쓴다.
- Jira: kuk4815.atlassian.net, 프로젝트 "빅카트 팀", 키 `SCRUM`. 코드 주석과 문서의 `SCRUM-숫자` 는 이 이슈 번호다.
- 에이전트는 사용자가 요청하기 전에는 커밋·푸시·Jira 이슈 생성/수정을 하지 않는다.
- 비밀값(API 키, `google-services.json`, 키스토어, 서비스 계정 키, `local.properties`, `server/.env`)은 커밋하지 않는다. 모델 파일(`*.litertlm`)과 OCR 테스트 사진(`docs/ocr_test/`)도 올리지 않는다.

## 빌드·실행

**앱 (`android/` 에서)**

- 버전은 설치된 Android Studio 2026.1.4(내장 JBR 25) 이하 기준으로 고정: Gradle 9.1.0 · AGP 8.13.0 · Kotlin 2.2.21 · Paparazzi 2.0.0-alpha02. 이보다 새 버전으로 올리지 않는다(Gradle 8.x 는 JBR 25 에서 실행 불가, Paparazzi alpha05 이상은 AGP 8.13 과 충돌).
- 빌드: `./gradlew assembleDebug` (Gradle JDK = Android Studio 내장 JBR, Android SDK 36)
- 화면 PNG: `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug` (테스트는 각 모듈 `src/test` 의 `*ScreenshotTest`)
- 단위 테스트: `./gradlew testDebugUnitTest`, A01 하네스만: `./gradlew :ai:testDebugUnitTest`
- 서버 주소: 기본 `https://34-47-114-151.sslip.io/`(B 배포 서버. Swagger 는 운영에서 꺼져 있어 로컬 서버에서 본다). 로컬 서버는 `android/local.properties` 의 `bigcart.baseUrl=http://10.0.2.2:8080/`
- `android/local.properties` 의 선택 키: `kakao.restApiKey`(매장 선택 지도, 없으면 약도), `bigcart.onDeviceModel`(기본 `gemma-4-E2B-it.litertlm`), `bigcart.onDeviceBackend`(기본 `gpu`). `app/google-services.json` 이 있을 때만 FCM 플러그인을 적용한다.
- 가짜 로그인(Fake 저장소로 바꿨을 때만): 아무 이메일 → 고객 홈, `shopper*` → 쇼퍼 홈, `pending*` → 승인 대기

**서버 (`server/` 에서)**

- 실행: `cp .env.example .env` → `docker compose up -d`(MySQL) → `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`. `local` 프로필에서는 토큰 없이 `X-User-Id`·`X-User-Role` 헤더로 로그인 사용자를 정할 수 있고, Swagger(`/swagger-ui/index.html`)도 이 프로필에서만 열린다.
- 테스트: `./mvnw test` (Docker 필요)
