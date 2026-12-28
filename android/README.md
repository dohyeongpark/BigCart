# BigCart Android

Kotlin + Jetpack Compose(Material 3) + Hilt 멀티 모듈 스타터.

## 열기·실행

1. Android Studio 에서 **`android/` 폴더**를 연다 (저장소 루트 아님).
2. Gradle Sync → `app` 실행. 서버 없이 가짜 저장소로 전체 흐름이 돈다.
   - 로그인: 아무 이메일 + 4자 이상 비밀번호 → 고객 홈
   - `shopper` 로 시작하는 이메일 → 쇼퍼 홈 / `pending` 으로 시작하는 이메일 → 쇼퍼 "인증 대기" 화면
3. 명령줄
   - 빌드: `./gradlew assembleDebug`
   - 단위 테스트: `./gradlew testDebugUnitTest` (A01 하네스 테스트는 `./gradlew :ai:testDebugUnitTest`)

요구 사항: Android SDK 36, Gradle JDK 는 Android Studio 내장 JBR(별도 JDK 설치 불필요).

버전은 팀 PC에 설치된 Android Studio 2026.1.4(내장 JBR 25) 이하로만 쓴다(2026-12-13 기준).
Gradle 9.1.0(Java 25 에서 실행되는 최소 버전) · AGP 8.13.0 · Kotlin 2.2.21 · Paparazzi 2.0.0-alpha02.
Gradle 8.x 는 JBR 25 에서 실행되지 않는다. Paparazzi 2.0.0-alpha05 이상은 AGP 8.13 과 충돌해 빌드가 깨진다.

화면 PNG(피그마 비교용): `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug`
→ 각 모듈 `src/test/snapshots/images`. 비교 문서는 `docs/ui-compare/README.md`.

## 모듈

| 모듈 | 담당 | 내용 |
|---|---|---|
| `app` | A | Application, MainActivity, 전체 NavHost(자동 로그인·역할 분기) |
| `core` | A | 경로(`navigation/Routes.kt`), Retrofit 인터페이스·DTO(`network/`), 오류 코드 매핑, DataStore 토큰(`datastore/TokenStore`), 테마, FCM 수신 서비스(type 분기), 이름 마스킹 |
| `customer` | A | 회원·상품·장바구니(Room `cart_item`)·주문서(quote)·주문 상세(6단계)·내 정보·알림함·AI 장보기 진입 |
| `ai` | A | A01 온디바이스 AI 하네스, 카탈로그 캐시(Room `catalog_cache`), AI 장보기 화면 |
| `shopper` | A | 쇼퍼 하단 탭(오늘 주문·피킹·배달·마이)·주문 수락·매장 도착·품목별 장보기(⑤)·영수증 촬영/대조·결제 완료·배송·문 앞 배달 사진·승인 대기 |

의존 방향: `app → customer → ai → core`, `app → shopper → core`.

담당(2026-12-13 변경): Android 앱(화면 + 버튼 동작·API 연결·카메라·갤러리·위치·전화)은 전부 A(국가희). 서버·A02·A03 서버 처리는 B(박도형). 서버가 필요한 자리는 `TODO(B-서버)`.

## 디자인 시스템 (`core/.../designsystem`)

- 기준: Figma "BigCart — Android" 의 🎨 Design System 페이지(색·간격·라운드·텍스트 스타일·컴포넌트). 📱 Customer 페이지는 비어 있어서 화면 배치는 기획서 PDF(10~11쪽 ①~④)를 따랐다.
- `Color.kt`(BcColor·BcSpace·BcRadius), `Type.kt`(BcType), `Theme.kt`(라이트만, 다크는 TODO), `Components.kt`(BcButton, BcChip, StatusBadge, 검색창, 상단바, 하단 탭, FloatingCartBar, 상품 카드, ItemRow, OrderStepper 등), `Catalog.kt`(카테고리·상품 이모지 썸네일).
- 본문 글꼴은 시스템 한글 글꼴(Noto Sans KR 계열), 브랜드 글자만 Jua(`res/font/jua_regular.ttf`, SIL OFL 1.1)를 넣었다.
- 고객 화면 구조: `CustomerHome` = 하단 탭 5개(홈·상품 둘러보기·AI 장보기·소분 구매·마이, `ui/main/CustomerMainScreen.kt`). 상품 상세·장바구니·주문서·주문 상세·알림함은 그 위에 쌓인다.

### 금액 표시 규칙

- 앱은 금액을 **계산하지 않는다**. 장바구니 하단 바·장바구니 합계·주문서는 서버 `quote` 응답(`customer/data/CartQuote.kt`)을, 주문 상세는 서버 주문 응답을 그대로 보여 준다. 가짜 저장소의 quote 는 서버를 흉내 낸 것이다.
- 예외: AI 장보기 후보 카드의 "합계 / 예산 N% 사용"은 A01 예산 검증 값(카탈로그 가격 기준)이다. 카드에 "실제 결제 금액은 주문서에서 확인해요"를 함께 표시한다.

## 가짜 ↔ 실제 저장소 교체

`customer/.../di/RepositoryModule.kt`, `shopper/.../di/ShopperRepositoryModule.kt` 의 `@Binds` 대상만 `Fake*Repository` → `Remote*Repository` 로 바꾼다.
인터페이스(`data/repository/Repositories.kt`)는 명세서 9장 API 와 1:1 이다.

2026-12-17 부터 두 모듈 모두 `Remote*Repository` 에 연결돼 있고, 서버 주소 기본값은 배포 서버 `https://34-47-114-151.sslip.io/` 다(Swagger 는 배포 서버에서 꺼져 있다. `local` 프로필로 띄운 로컬 서버의 `/swagger-ui/index.html` 에서 본다).
PC 의 로컬 서버를 쓸 때만 `android/local.properties` 에 넣는다(커밋 안 됨).

```
bigcart.baseUrl=http://10.0.2.2:8080/
```

매장 선택 화면의 카카오 지도는 같은 파일에 REST API 키를 넣어야 나온다(커밋 안 됨). 키가 없으면 약도로 보여 준다.

```
kakao.restApiKey=<카카오 개발자 콘솔의 REST API 키>
```

2026-12-14 기준 서버에 열린 API 는 `GET /api/catalog` 하나다(AI 장보기 카탈로그 동기화, 이미 실제 서버로 호출). 나머지(로그인·상품·주문·회원·쇼퍼)는 서버 API 가 생길 때까지 가짜 저장소를 쓴다.

### AI 장보기 모델 (온디바이스 · LiteRT-LM)

AI 장보기는 `ai/.../engine/LiteRtLmEngine.kt` 가 기기 안의 `.litertlm` 모델로 추론한다. 대화는 기기 밖으로 나가지 않는다. 선택 설정은 `local.properties` 에 둔다.

```
# 선택: 모델 파일 이름(비우면 모델 폴더의 첫 .litertlm)
# bigcart.onDeviceModel=gemma-4-E2B-it.litertlm
# 선택: gpu(기본, 실패 시 CPU) 또는 cpu
# bigcart.onDeviceBackend=gpu
```

모델 파일이 없으면 규칙 기반 추천으로 동작한다.

## 비밀값

`google-services.json`, 키스토어, 서비스 계정 키는 커밋하지 않는다(`.gitignore` 에 포함).
FCM 을 쓰려면 Firebase 콘솔에서 받은 `google-services.json` 을 `android/app/` 에 두면 빌드 때 자동으로 플러그인이 적용된다. 파일이 없어도 빌드·실행은 된다.

## A01 하네스 (`ai/src/main/java/com/bigcart/ai/harness`)

순수 Kotlin(Android 의존 없음)이라 JVM 단위 테스트로 검증한다.

| 단계 | 클래스 |
|---|---|
| 카탈로그 동기화 (`GET /api/catalog?version=`, 304 스킵, 오프라인이면 캐시) | `data/CatalogRepository` |
| 입력 가드 (200자, 주입·무관 요청 거절) | `InputGuard` |
| 예산·기간·인원 정규식 추출 | `ConstraintExtractor` |
| RAG 검색 | `ProductRetriever` |
| Gemma 도구 호출 (`searchProducts`, `addCandidate`, 상한 8회) | `ShoppingAgent`, `ModelOutputParser`, `PromptBuilder` |
| 출력 검증 (없는 ID 제거, 이름·가격 덮어쓰기, 예산 초과 시 뒤에서부터 제거) | `OutputValidator` |
| 형식 오류 3회 → 규칙 기반 추천 | `RuleBasedRecommender` |

- 모델 파일이 없으면 `LiteRtLmEngine.isAvailable()` 이 false → 규칙 기반으로 동작한다.
- 모델은 APK 에 넣지 않는다: `adb push 모델.litertlm /sdcard/Android/data/com.bigcart.app/files/llm/`
- 평가용 고정 요청 20개: `ai/src/test/resources/eval_requests_v1.txt` (`EvalRequestsTest` 가 결과를 출력)

## 남은 TODO (검색: `TODO(`)

- `TODO(명세 9장)`: API 경로·필드명·오류 코드를 명세서 9장과 대조 (현재는 CLAUDE.md 기준 추정)
- `TODO(A01)`: MediaPipe 의존성 추가와 추론 연결, 프롬프트 원문을 `docs/prompts/` 에 기록
- `TODO(F22)`: 재주문, 상품평, 길찾기
- `TODO(B-서버)`: 쇼퍼 동작 API(수락·매장 도착·담음/품절·영수증 인식/금액 수정·결제 완료·배송 출발·문 앞 배달 완료)는 앱에서 `core/network/api/ShopperApi.kt` 경로로 부른다(경로는 추정, `TODO(명세 9장)`). 서버가 같은 경로를 열면 `ShopperRepositoryModule` 바인딩을 Remote 로 바꾼다.
