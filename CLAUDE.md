# BigCart — 코딩 에이전트 작업 규칙

회원권 없는 고객이 앱으로 주문하면 인증 쇼퍼가 창고형 매장(코스트코 대구점·대구혁신도시점)에서 대신 장을 봐 문 앞까지 배송하는 O2O 장보기 대행 앱. SSAFY 최종 관통 PJT, 2026.12.11 ~ 12.24, 2인 팀(A 국가희, B 박도형).

- 기준 문서: `docs/BigCart 개발 명세서.md`(요구사항·API·오류 코드·상태 흐름), `docs/BigCart 서버 구조.md`, `docs/BigCart DB 설계.md`. 개발 중에 쓴 역할 분담·요청 문서는 `docs/archive/` 에 있다. 아직 저장소에 없으면 이 파일과 `android/README.md` 를 기준으로 하고 추정한 부분에 `TODO(명세 9장)` 를 남긴다.
- 요구사항 번호(A01, F06, S03 등)로 지시하면 명세서의 해당 항목을 먼저 읽고 작업한다.
- 미확정 사항은 지어내지 말고 `TODO:` 로 남긴다.

## 역할 분담 (2026-12-11 확정, 2026-12-13 변경: 앱 기능도 A)

작업을 시작하기 전에 지금 누구의 작업인지(A/B) 확인하고, 상대 영역은 고치지 말고 변경 제안만 남긴다.

**A — 국가희: Android 앱 전부(화면 + 버튼 동작·기기 기능) + A01**
- `customer/`, `shopper/`, `ai/` 의 화면 UI와 버튼 동작. 쇼퍼 앱도 A가 만든다.
- `core/` 앱 뼈대: 네비게이션(`navigation/Routes.kt`), 디자인 시스템(`designsystem/`), 테마, DTO·Retrofit 인터페이스, `apiCall`.
- 앱 기능: ViewModel 동작, Remote Repository·API 연결, 가짜 Repository(서버 없이 모든 버튼 흐름 확인), 카메라·갤러리·위치·전화 같은 기기 기능과 권한.
- `ai/` A01 온디바이스 AI 장보기 하네스(아래 A01 규칙).
- 서버 API 가 아직 없거나 서버 판단이 필요한 자리는 `// TODO(B-서버): <무엇>` 을 단다. API 경로를 추정했으면 `TODO(명세 9장)` 도 함께 단다.

**B — 박도형: 서버**
- `server/` 전체, 금액 계산·주문 상태 전이, A02(후기 요약), A03(영수증 OCR) 서버 처리, 관리자 웹.
- 앱이 부르는 API(경로·요청·응답·오류 코드)는 `core/network` 의 Retrofit 인터페이스·DTO 와 맞춘다. 다르면 B 가 알려 주고 A 가 앱 쪽을 고친다.
- TODO(B-서버): 박도형님이 서버 작업 규칙(패키지 구조, API 응답 형식, 테스트 방식 등)을 여기에 채운다.

**공통**
- 앱은 금액을 계산하거나 상태를 판단하지 않는다. 서버가 준 값을 **표시만** 한다(주문서 금액은 `POST /api/orders/quote` 응답, 쇼퍼 동작은 서버가 돌려준 주문을 다시 표시, 영수증 대조 결과도 서버 값).
- 기능 하나를 A의 앱 이슈와 B의 서버 이슈로 나눠 관리한다.

## 저장소 구조

```
android/   Kotlin 앱 (Android Studio 에서 이 폴더를 연다)
  app/       Application, MainActivity, 전체 NavHost(자동 로그인·role 분기)
  core/      Routes, designsystem, network(api·dto·ApiResult), datastore(TokenStore), fcm, util(NameMasker)
  customer/  고객 화면 + data/{fake,remote,repository} + di/RepositoryModule
  shopper/   쇼퍼 화면 + data/{fake,remote,repository} + di/ShopperRepositoryModule
  ai/        A01 harness/(순수 Kotlin), data/(Room catalog_cache), engine/(MediaPipe), ui/
server/    Spring Boot 3 + 관리자 웹(Thymeleaf) — B
docs/      명세서, prompts/(생성형 AI 프롬프트 원문, 제출물)
```

의존 방향: `app → customer → ai → core`, `app → shopper → core`. 역방향 의존을 만들지 않는다.

## Android UI 규칙

- Kotlin, Jetpack Compose **Material 3**, MVVM, Coroutines/Flow, Hilt, Retrofit2, Room, Navigation, DataStore.
- 디자인 기준: Figma `qPeFxeC0zpyrEPQokUEX5q`("BigCart — Android")의 Design System 페이지 토큰·컴포넌트 + 기획서 PDF 화면(①~⑥). Figma에 없는 화면은 PDF 배치를 따른다.
- 색·간격·라운드·글자는 `core/designsystem` 의 `BcColor`·`BcSpace`·`BcRadius`·`BcType` 만 쓴다. 하드코딩한 `Color(0x...)`·`dp` 숫자를 화면에 새로 넣지 않는다. 필요한 토큰이 없으면 designsystem 에 먼저 추가한다.
- 공통 컴포넌트(`BcButton`, `BcChip`, `StatusBadge`, `OrderStepper`, `ItemRow` 등)가 있으면 재사용한다.
- 화면마다 `@Preview` 를 두고, 로딩·빈 목록·오류 상태도 보이게 한다.
- 다른 사람에게 보이는 이름은 `NameMasker` 로 가려서 표시한다. 쇼퍼 마이 탭의 내 이름은 가리지 않는다(SCRUM-83).
- 가짜↔실제 교체는 `RepositoryModule.kt` / `ShopperRepositoryModule.kt` 의 `@Binds` 만 바꾼다. Repository 인터페이스는 명세서 9장 API 와 1:1 로 둔다.

## Kotlin 주의점 (실제로 겪은 것)

- KDoc·블록 주석 안에 `/*` 글자를 쓰지 않는다(예: `color/*`, `api/*`). Kotlin 은 블록 주석이 중첩돼서 주석이 닫히지 않고 파일 전체가 깨진다. 경로는 `color 아래 파일`처럼 풀어 쓴다.
- 클라우드 환경은 `dl.google.com` 이 막혀 Android 빌드가 안 된다. 거기서는 순수 Kotlin 로직만 JVM 테스트하고, 전체 빌드는 PC의 Android Studio 에서 확인했다고 적기 전까지 "확인 필요"로 보고한다.

## A01 온디바이스 AI 장보기 — 반드시 지킬 규칙

2026-12-16 변경: SSAFY GMS 엔진과 키를 없애고 온디바이스 LiteRT-LM(`ai/engine/LiteRtLmEngine`, `.litertlm` 모델)으로 돌아왔다. 대화는 기기 밖으로 나가지 않는다. 클라우드 모델 비교 기록은 `docs/ai/AI_model_analysis.md` 에 남아 있다.

처리 순서(하네스): 카탈로그 동기화 → 입력 가드 → RAG 검색 → Gemma 도구 호출 → **출력 검증** → 사용자 확인 → 후속 요청 → 실패 처리. 자세한 내용은 명세서 4장 A01.

- 대화 내용과 주문 이력은 **절대 서버로 보내지 않는다.** A01이 서버에 기대는 것은 `GET /api/catalog?version=` 하나뿐(Room `catalog_cache`에 캐시, 304면 스킵).
- 입력 가드: 200자 제한, 장보기 무관 요청 거절, 예산·기간·인원은 정규식으로 먼저 추출.
- 도구: `searchProducts(query, category, maxPrice)`, `addCandidate(productId, qty, reason)`. 요청당 호출 상한 8회.
- 출력 검증: 카탈로그에 없는 ID 제거, 이름·가격은 카탈로그 값으로 덮어씀(모델이 만든 숫자는 표시 금지), 예산 초과 시 마지막 후보부터 제거.
- 형식 오류는 재시도, 3회 실패 시 규칙 기반 추천(검색 결과 인기순으로 예산까지)으로 대체. 모델 파일이 없어도 규칙 기반으로 동작해야 한다.
- 추론은 메인 스레드를 막지 않고 생성 중 표시. 비행기 모드에서도 동작해야 한다.
- 화면 문구: "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요"
- **출력 검증·입력 가드는 AI로 대충 생성하지 말고 단위 테스트를 함께 작성한다.**
- 평가용 예시 요청 20개를 고정해 두고 프롬프트 변경 시 결과를 기록한다(보고서 "AI 적용 결과"용).

## 도메인 요약 (앱이 알아야 할 것)

- 주문 상태: `PLACED → ASSIGNED → SHOPPING → PAID → DELIVERING → COMPLETED`, 취소 `CANCELED`. 6단계 진행 바는 서버 `status` 를 그대로 표시.
- 품목 상태: `PENDING / PICKED / SOLD_OUT`. 품절은 대체 없이 차액 환불, 전 품목 품절 시 서버가 자동 취소.
- 고객 취소는 `PLACED` 에서만 → 그 외 상태에선 취소 버튼 숨김.
- 수령 방식: 문 앞 배송 하나뿐(픽업존 없음). 선택 매장에서 직선 20km 이내만 주문 가능, 범위 밖이면 주문 버튼 비활성화+사유.
- 장바구니는 로컬 Room(`cart_item`), 주문 시 서버로 전송.
- 화면 갱신: 주문 상세가 열려 있을 때 FCM 데이터 메시지를 받으면 재조회, 화면 재진입 시에도 재조회. 고객 주문 상세는 화면이 보이는 동안 10초마다도 재조회하고 수령 완료·취소면 멈춘다(SCRUM-95).
- 로그인 응답의 `role`(CUSTOMER/SHOPPER)로 홈 분기. 승인 전 쇼퍼는 "인증 대기 중" 화면.
- 인증 헤더 `Authorization: Bearer {JWT}`. 오류 코드는 명세서 9장 표(EMAIL_DUPLICATED 등)를 그대로 매핑.

## Git·Jira

- Jira: kuk4815.atlassian.net, 프로젝트 "빅카트 팀", 키 `SCRUM`. 작업은 이슈 단위.
- 브랜치: `feature/SCRUM-12-짧은-설명` (기본 브랜치 `master`). MR은 작게.
- 커밋: `SCRUM-12 feat: 설명` (`feat`·`fix`·`refactor`·`docs`·`test`·`chore`).
- 에이전트는 사용자가 요청하기 전에는 커밋·푸시·Jira 이슈 생성/수정을 하지 않는다.
- 비밀값(API 키, `google-services.json`, 키스토어, 서비스 계정 키, `local.properties`)은 커밋하지 않는다.

## 빌드·실행 (`android/` 에서)

- 버전은 설치된 Android Studio 2026.1.4(내장 JBR 25) 이하 기준으로 고정: Gradle 9.1.0 · AGP 8.13.0 · Kotlin 2.2.21 · Paparazzi 2.0.0-alpha02. 이보다 새 버전으로 올리지 않는다(Gradle 8.x 는 JBR 25 에서 실행 불가, Paparazzi alpha05 이상은 AGP 8.13 과 충돌).
- 빌드: `./gradlew assembleDebug` (Gradle JDK = Android Studio 내장 JBR, Android SDK 36)
- 화면 PNG: `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug` (테스트는 각 모듈 `src/test` 의 `*ScreenshotTest`)
- 단위 테스트: `./gradlew testDebugUnitTest`, A01 하네스만: `./gradlew :ai:testDebugUnitTest`
- 서버 주소: 기본 `https://34-47-114-151.sslip.io/`(B 배포 서버, Swagger `/swagger-ui/index.html`). 로컬 서버는 `android/local.properties` 의 `bigcart.baseUrl=http://10.0.2.2:8080/`
- 가짜 로그인(Fake 저장소로 바꿨을 때만): 아무 이메일 → 고객 홈, `shopper*` → 쇼퍼 홈, `pending*` → 승인 대기
