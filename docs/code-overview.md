# BigCart Android 코드 정리

> 기준: 2026-12-24 `master` 최종 코드의 `android/` 폴더.
> 코드를 읽어서 정리한 문서다. 서버는 `docs/BigCart 서버 구조.md`, API 는 `docs/BigCart 개발 명세서.md` 9장을 본다.

## 목차

1. [한눈에 보기](#1-한눈에-보기)
2. [빌드 설정과 버전](#2-빌드-설정과-버전)
3. [아키텍처 원칙](#3-아키텍처-원칙)
4. [화면 흐름](#4-화면-흐름)
5. [app 모듈](#5-app-모듈)
6. [core 모듈](#6-core-모듈)
7. [customer 모듈](#7-customer-모듈)
8. [ai 모듈 (A01 온디바이스 AI)](#8-ai-모듈-a01-온디바이스-ai)
9. [shopper 모듈](#9-shopper-모듈)
10. [API 목록](#10-api-목록)
11. [테스트](#11-테스트)
12. [남은 TODO](#12-남은-todo)

---

## 1. 한눈에 보기

- **기술**: Kotlin 2.2.21 · Jetpack Compose(Material 3) · Hilt · Navigation Compose(type-safe route) · Room · DataStore · Retrofit 3 + kotlinx.serialization · OkHttp 5 · Coil 3 · FCM · CameraX · ML Kit Text Recognition(한국어) · Play services Location · LiteRT-LM · Paparazzi(스냅샷).
- **모듈 5개**

| 모듈 | 하는 일 |
|---|---|
| `app` | Application, MainActivity(권한·푸시로 열기), 시작 화면 애니메이션, 전체 NavHost(자동 로그인·역할별 홈 분기) |
| `core` | 경로(Route), Retrofit API·DTO, 오류 코드, 토큰 저장소, 디자인 시스템, FCM, 공통 유틸 |
| `customer` | 고객 앱: 로그인·가입·계정 찾기, 매장 선택, 홈·검색, 상품 둘러보기, 상품 상세·후기, 장바구니(서버 + Room 사본), 주문서, 주문내역·상세, 재주문, 소분 구매, 찜, 알림함, 마이, AI 장보기 진입 |
| `ai` | A01 온디바이스 AI 하네스, 카탈로그 캐시(Room), LiteRT-LM 엔진, AI 장보기 화면 |
| `shopper` | 쇼퍼 앱: 가입·회원권 인증, 하단 탭 4개, 주문 진행(수락→도착→장보기→영수증→결제→배송→완료), 소분 구매 배달, 영수증 OCR·대조(A03), 매장 도착 지오펜스, 배송 중 위치 보내기, 정산 내역 |

- **의존 방향**: `app → customer → ai → core`, `app → shopper → core`

```
android/
├─ app/        BigCartApp, MainActivity, SplashExit, di, navigation/BigCartNavHost
├─ core/       datastore, designsystem, di, fcm, model, navigation, network(api·dto), util
├─ customer/   data(cart·fake·groupbuy·location·remote·repository), di, navigation,
│              ui(ai·auth·cart·category·common·groupbuy·home·main·mypage·notification·order·product·review·store·wishlist)
├─ ai/         data(Room 캐시), di, engine(LiteRT-LM), harness(순수 Kotlin), ui
└─ shopper/    data(fake·remote·repository), device, di, membership, navigation, receipt,
               ui(common·completed·home·main·membership·order·pending·receipt·settlement·signup)
```

---

## 2. 빌드 설정과 버전

| 파일 | 내용 |
|---|---|
| `settings.gradle.kts` | 저장소(google·mavenCentral), 모듈 5개 include, 프로젝트명 BigCart |
| `build.gradle.kts` (루트) | 플러그인 버전 선언만 |
| `gradle/libs.versions.toml` | 버전 카탈로그. Android Studio 2026.1.4(내장 JBR 25) 이하로 고정 |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle 9.1.0 (JBR 25에서 실행되는 최소 버전) |
| `*/build.gradle.kts` | 모듈별 의존성. `app`은 `google-services.json`이 있을 때만 FCM 플러그인 적용 |

주요 버전: AGP 8.13.0 · Kotlin 2.2.21 · KSP 2.2.21-2.0.5 · Hilt 2.57.2 · Compose BOM 2025.10.01 · Navigation 2.9.5 · Room 2.8.3 · Retrofit 3.0.0 · OkHttp 5.2.1 · Coil 3.3.0 · CameraX 1.5.0 · ML Kit 한국어 16.0.1 · LiteRT-LM 0.20.1 · Paparazzi 2.0.0-alpha02 (alpha05 이상은 AGP 8.13과 충돌).

`android/local.properties` 로 바꾸는 값(커밋하지 않는다):

| 키 | 기본값 | 내용 |
|---|---|---|
| `bigcart.baseUrl` | `https://34-47-114-151.sslip.io/` (배포 서버) | 로컬 서버를 쓸 때만 `http://10.0.2.2:8080/` 처럼 넣는다 |
| `kakao.restApiKey` | 없음 | 매장 선택 화면의 카카오 지도. 없으면 약도로 보여 준다 |
| `bigcart.onDeviceModel` | `gemma-4-E2B-it.litertlm` | AI 장보기 모델 파일 이름 |
| `bigcart.onDeviceBackend` | `gpu` | `gpu`(실패하면 CPU) 또는 `cpu` |

---

## 3. 아키텍처 원칙

코드 전체에 반복되는 규칙이다.

1. **앱은 금액을 계산하지 않는다.** 장바구니·주문서 금액은 서버 견적(`POST api/orders/quote`) 값, 주문 상세·쇼퍼 화면 금액은 서버 주문 응답 값만 표시한다. 예외: AI 장보기 후보의 합계·예산 사용률(카탈로그 가격 기준, "실제 결제 금액은 주문서에서 확인" 문구 함께 표시).
2. **앱은 상태를 전이하지 않는다.** 주문 status(`PLACED → ASSIGNED → SHOPPING → PAID → DELIVERING → COMPLETED`, `CANCELED`)는 서버가 바꾸고, 앱은 서버가 돌려준 주문을 다시 그린다.
3. **화면 = ViewModel + Repository 인터페이스.** 저장소는 `Fake*`(서버 없이 화면 확인·테스트)와 `Remote*`(Retrofit) 두 구현이 있고, DI 모듈의 `@Binds` 한 줄로 교체한다. 2026-12-17 부터 둘 다 `Remote*` 에 연결돼 있다.
   - 고객: `customer/di/RepositoryModule.kt`
   - 쇼퍼: `shopper/di/ShopperRepositoryModule.kt`
4. **모든 저장소 메서드는 `Result<T>`.** `core/network/ApiResult.kt`의 `apiCall {}`이 서버 오류 본문을 `ApiErrorCode`로 바꾸고, 화면은 `code.message`를 토스트·오류 문구로 보여 준다.
5. **화면 상태**: `UiState<T>` = `Loading / Success / Error` (`core/designsystem/CommonUi.kt`).
6. **화면은 "상태 없는 본문(Content)"과 "ViewModel 연결(Screen)"로 나눈다.** Content는 미리보기·Paparazzi 스냅샷에서 그대로 그린다.
7. **화면 갱신은 FCM 이 기본이고, 일부 화면은 10초마다도 다시 조회한다.** `FcmEventBus`를 화면이 구독하다가 자기 주문 이벤트가 오면 재조회한다. 고객 주문 상세, 소분 구매 탭, 소분 주문 화면은 보이는 동안 10초마다 다시 받는다(`OrderDetailViewModel.POLL_INTERVAL_MS`). 주문 상세는 수령 완료·취소면 멈춘다.
8. **AI 대화는 기기 밖으로 나가지 않는다.** A01이 서버에 기대는 것은 카탈로그 동기화(`GET api/catalog?version=`) 하나뿐.
9. **영수증·회원권 카드는 기기에서 먼저 읽는다.** 영수증 사진은 서버로 보내지 않고 숫자만 보낸다. 회원권 카드는 기기에서 확인을 통과한 사진만 서버에 제출한다.
10. **기기 안 데이터는 회원별로 나눈다.** 장바구니(Room)는 JWT 의 회원 id(`util/Jwt.kt`)로 나누고, 뒤에서 보내는 요청은 `TokenOwner` 로 그 회원의 토큰일 때만 보낸다.

---

## 4. 화면 흐름

### 4.1 전체 진입

```mermaid
flowchart TD
    Splash -->|저장 토큰 없음| Login
    Splash -->|CUSTOMER| CustomerHome
    Splash -->|SHOPPER, 승인 전| ShopperPending
    Splash -->|SHOPPER, 승인| ShopperHome
    Login --> Signup
    Login --> FindId & FindPassword
    Login -->|쇼퍼 지원하기| ShopperApply --> ShopperSignup
    Login -->|로그인 성공, role로 분기| CustomerHome & ShopperPending & ShopperHome
```

- 분기 함수: `app/navigation/BigCartNavHost.kt`의 `homeFor(role, approved)`.
- 로그인 화면은 고객·쇼퍼 탭으로 나뉜다. 탭과 다른 역할의 계정으로 로그인하면 `RoleMismatchException` 으로 막는다.
- 가짜 저장소로 바꿨을 때의 로그인: 아무 이메일 → 고객 홈, `shopper*` → 쇼퍼 홈, `pending*` → 승인 대기.

### 4.2 고객

```mermaid
flowchart LR
    subgraph CustomerHome[CustomerHome 하단 탭 5개]
      Home[홈] --- Category[상품 둘러보기] --- AI[AI 장보기] --- GroupBuy[소분 구매] --- My[마이]
    end
    Home --> ProductDetail
    Category --> ProductDetail
    Home -->|장바구니 바| Cart
    AI -->|장바구니 확인| Cart
    ProductDetail -->|담기| Cart
    Cart --> Checkout --> OrderDetail
    GroupBuy --> SmallCart --> SmallCheckout --> SplitOrder
    My --> OrderList --> OrderDetail
    My --> Wishlist & NicknameEdit & Notifications
    My --> ProfileEdit --> Withdraw
    OrderDetail --> DeliveryCompleted --> ReviewEdit
    OrderList --> ReorderReview --> Cart
    Notifications --> OrderDetail
```

- 탭 화면은 `CustomerMainScreen` 안에서 바뀌고, 나머지 화면은 NavHost로 그 위에 쌓인다.
- "주문내역" 탭 자리를 "소분 구매"가 대신하고, 주문내역은 마이 탭에서 연다(피그마 2026-12-21).
- 소분 구매의 방 목록·방 만들기·방 상세·수량 선택은 탭 안에서 바뀌는 단계다(`GroupBuyTab`).

### 4.3 쇼퍼

```mermaid
flowchart TD
    ShopperHome[쇼퍼 메인 하단 탭: 오늘 주문 · 새 배송 · 배달 · 마이] --> ShopperOrder
    ShopperOrder -->|PLACED: 주문 수락| ShopperOrder
    ShopperOrder -->|ASSIGNED: 매장 도착 · 장보기 시작| ShopperOrder
    ShopperOrder -->|SHOPPING: 담음 / 품절| ShopperOrder
    ShopperOrder -->|모든 품목 처리 후| Receipt[ShopperReceipt]
    Receipt -->|촬영/갤러리 → 기기 OCR·대조 → 결제 완료 → 배송 출발| ShopperOrder
    ShopperOrder -->|PAID: 배송 출발| ShopperOrder
    ShopperOrder -->|DELIVERING: 문 앞 사진 찍고 배달 완료| ShopperOrder
    ShopperHome --> ShopperSettlement & ShopperCompletedDeliveries & ShopperMembership
```

쇼퍼 주문 화면 하단 버튼(`ShopperOrderScreen.kt`):

| 서버 status | 버튼 | 동작 |
|---|---|---|
| PLACED | 주문 수락 | `accept` |
| ASSIGNED | 매장 도착 · 장보기 시작 | 현재 위치를 얻어 `arrive` (판단은 서버) |
| SHOPPING | 영수증 화면으로 | 처리하지 않은 품목이 남아 있으면 비활성 |
| PAID | 배송 출발 | `depart`. 배송 중 위치 보내기를 켠다 |
| DELIVERING | 문 앞 사진 찍고 배달 완료 | 카메라 → `doorDelivered`. 소분 주문은 배송지마다 찍는다 |
| COMPLETED / CANCELED | 목록으로 | 뒤로 |

---

## 5. app 모듈

| 파일 | 역할 |
|---|---|
| `BigCartApp.kt` | `@HiltAndroidApp` Application |
| `MainActivity.kt` | Compose 진입점. 첫 실행 권한 흐름(알림, 정확한 위치, 백그라운드 위치)과 그 사이의 안내. 주문 푸시나 매장 도착 알림을 눌러 들어오면 그 주문 화면으로 보낸다. 화면 위 푸시 배너를 받는다 |
| `SplashExit.kt` | 시작 화면이 끝날 때 앱 아이콘의 카트가 달려 나가는 애니메이션(`SplashGate`) |
| `navigation/BigCartNavHost.kt` | `SessionViewModel`(TokenStore 보유), `homeFor(role, approved)`. Splash에서 저장된 세션으로 자동 로그인, Login·Signup·FindId·FindPassword·ShopperApply·ShopperSignup, `customerGraph`, `shopperGraph` 연결. 쇼퍼 로그아웃도 `POST api/auth/logout` 을 부른다 |
| `di/ShopperSignupModule.kt` | 쇼퍼 가입 화면(shopper 모듈)이 customer 모듈의 인증 저장소를 쓰게 잇는다. shopper 가 customer 에 의존하지 않아서 app 에 둔다 |

---

## 6. core 모듈

### 6.1 datastore

| 파일 | 역할 |
|---|---|
| `TokenStore.kt` | DataStore에 JWT·역할·승인 여부 저장. 자동 로그인과 로그아웃의 기준. OkHttp 인터셉터가 동기로 읽도록 토큰을 메모리에도 둔다. 계정이 바뀌면(로그인·로그아웃·만료) 앞 계정의 상단바 알림도 지운다 |

### 6.2 designsystem (Figma "BigCart — Android" Design System 기준)

| 파일 | 역할 |
|---|---|
| `Color.kt` | `BcColor`, `BcSpace`, `BcRadius` 토큰 |
| `Type.kt` | `BcType` 텍스트 스타일. 본문은 시스템 한글 글꼴, 브랜드 글자만 Jua |
| `Theme.kt` | `BigCartTheme` (라이트만, 다크는 TODO) |
| `Catalog.kt` | `BcIcons`, `ProductArt`, `ProductVisual`(카테고리·상품명으로 썸네일 선택) |
| `CommonUi.kt` | `Int.toWon()`(표시용 "12,300원"), `LoadingBox`, `ErrorBox`, `UiState` |
| `Components.kt` | 피그마 컴포넌트의 Compose 버전 (아래 표) |
| `DeliveryProgress.kt` | `DeliveryProgressCard`: 배송 중 주문 상세의 배달 현황 막대(쇼퍼와 내 프로필 사진) |
| `ProfileAvatar.kt` | 동그란 프로필 사진과 사진 고르기 |
| `PushBanner.kt` | 앱을 보고 있을 때 화면 위쪽에 뜨는 푸시 배너 |

`Components.kt` 주요 컴포넌트:

| 컴포넌트 | 설명 |
|---|---|
| `BcButton` (`Primary/Secondary/Text`) | 기본 버튼, 아이콘·비활성 지원 |
| `BcChip`, `BcLoginTabs`, `BcSubTabs`, `BcRoleBadge` | 선택 칩, 로그인 탭, 하위 탭, 역할 배지 |
| `StatusBadge` (`BadgeState`) | 품목 상태 배지 |
| `BcSearchBar` | 검색창 |
| `StoreTopAppBar`, `DetailTopAppBar`, `NotificationAction`, `IconBox`, `CartIconButton` | 상단바와 상단 버튼 |
| `CustomerBottomNavigation`, `ShopperBottomNavigation`, `BottomNavScaffold` | 하단 탭(고객 5개 / 쇼퍼 4개). 반투명 유리 효과(`BcBackdrop`, `bcGlass`) |
| `FloatingCartBar` | 하단 떠 있는 장바구니 바 (금액은 서버 quote 값만) |
| `ProductThumb`, `ProductCardGrid`, `ProductCardList`, `AddCartButton` | 상품 썸네일·카드·담기 버튼 |
| `ItemRow` | 주문/피킹 품목 카드, 아래쪽 `actions` 영역(담음·품절 버튼) |
| `OrderStepper`, `DeliveryTimeLine` | 6단계 진행 카드, 배송 날짜·시간 줄 |
| `BcCard`, `NoticeCard`, `StatusNotice`, `SectionHeader`, `AmountLine` | 카드·안내 카드·섹션 제목·금액 줄 |
| `ContentState`, `ContentStateCard`, `SkeletonCard` | 빈 화면·오류·로딩 스켈레톤 |
| `BottomActionBar`, `BcBottomSheet`, `SheetResultHeader` | 화면 하단 고정 버튼 영역, 바텀시트 |
| `BcTextField`, `BcUnderlineTextField`, `BcFilledField`, `BcCheckRow`, `BcLinkRow` | 입력칸, 체크 줄, 링크 줄 |

### 6.3 network

| 파일 | 역할 |
|---|---|
| `ApiResult.kt` | `ApiErrorCode`(서버 `ErrorCode` 와 같은 이름 + `NETWORK`, `UNKNOWN`), `ApiException`, `apiCall {}`. 모르는 코드는 HTTP 상태로 대신 판단한다 |
| `AuthInterceptor.kt` | 모든 요청에 `Authorization: Bearer {JWT}`. `TokenOwner` 가 붙은 요청(장바구니)은 지금 토큰이 그 회원 것일 때만 보낸다 |
| `api/AuthApi.kt` | 가입·이메일 확인·닉네임 확인·로그인·로그아웃·회원 탈퇴·아이디 찾기·비밀번호 재설정 |
| `api/MemberApi.kt` | 내 정보·이름과 휴대폰 번호 수정·닉네임 변경·프로필 사진·FCM 토큰 등록·알림함(목록·모두 읽음·삭제) |
| `api/ProductApi.kt` | 매장·상품 목록(페이지)·상품 상세 |
| `api/ReviewApi.kt` | 후기 목록·쓰기·내 후기 한 건 읽기(고칠 수 있는 기한 포함)·고치기·지우기·신고 |
| `api/CartApi.kt` | 내 장바구니 조회·수량 정하기·빼기 |
| `api/AddressApi.kt` | 내 배송지 조회·추가·수정·삭제·기본 지정 |
| `api/OrderApi.kt` | 견적(quote)·주문 생성·내 주문·주문 상세·취소 |
| `api/SplitRoomApi.kt` | 소분 방: 나눌 상품·목록·상세·만들기·삭제·견적·참여·수량 수정·나가기 |
| `api/CatalogApi.kt` | A01 카탈로그(304 구분 위해 `Response`로 감쌈) |
| `api/ShopperApi.kt` | 쇼퍼 주문 목록·상세·정산, 동작 API(수락·도착·담음·품절·영수증 숫자·결제·출발·문 앞 배달), 위치 보내기, 회원권 제출·조회 |
| `dto/` | API 마다 요청·응답 DTO(`AuthDto`, `MemberDto`, `ProductDto`, `CartDto`, `AddressDto`, `OrderDto`, `SplitRoomDto`, `CatalogDto`, `ShopperDto`). 입력 규칙(`NicknameRule`, `ReviewRule`, `CartRule`, `ProductSearchRule`)도 여기 있다 |

### 6.4 그 밖

| 파일 | 역할 |
|---|---|
| `di/NetworkModule.kt` | Json(ignoreUnknownKeys), OkHttp(인터셉터·로깅), Retrofit(baseUrl = BuildConfig), 각 Api 제공 |
| `model/OrderStatus.kt` | `OrderStatus`(라벨 + 진행 단계 0~5), `ItemStatus` |
| `navigation/Routes.kt` | `sealed interface Route` — Splash, Login, Signup, FindId, FindPassword, ShopperApply, ShopperSignup, ShopperPending, ShopperHome, CustomerHome, ProductList, ProductDetail, Cart, Checkout, OrderList, OrderDetail, MyPage, NicknameEdit, ProfileEdit, Withdraw, DeliveryCompleted, ReviewEdit, Notifications, AiShopping, ShopperOrder, ShopperReceipt, ShopperSettlement, ShopperCompletedDeliveries, ShopperMembership |
| `fcm/FcmEvents.kt` | `FcmType`(주문 상태 변경·품목 상태 변경·공지·소분 방 변경), `FcmEvent`, `FcmEventBus`(SharedFlow) |
| `fcm/BigCartMessagingService.kt` | FCM 수신 서비스. 새 토큰은 서버에 등록 |
| `fcm/NotificationPushReceiver.kt` | 지금 로그인한 회원 앞으로 온 푸시만 받는다. 열린 화면에 알려 재조회하게 하고, 앱을 보고 있으면 배너, 아니면 시스템 팝업을 띄운다. 제목이 없는 메시지는 재조회만 한다 |
| `fcm/AccountNotifier.kt` | 상단바 알림 표시·삭제. 알림을 누르면 그 주문 화면이 열린다 |
| `fcm/NotificationChannels.kt` | 화면 위로 뜨는 주문 알림 채널 |
| `fcm/PushBroadcast.kt` | 푸시를 앱 안 broadcast 로 전달 |
| `util/NameMasker.kt` | 이름 가리기("박도형" → "박○○") |
| `util/PlainTextRule.kt` | 한 줄 글자 칸에 줄바꿈·보이지 않는 글자가 없는지(서버 `@PlainText` 와 같은 규칙). 소분 방 제목을 보내기 전에 본다 |
| `util/Jwt.kt` | JWT 의 회원 id 읽기(기기 안 데이터를 회원별로 나누는 열쇠) |
| `util/DeliveryLabel.kt`, `util/DeliveryMarkers.kt` | 배송 날짜·시간 문구, 배달 현황 막대의 아이콘 위치 |
| `util/ExternalApps.kt` | 전화 앱, 지도 앱 열기 |
| `util/ProfileImage.kt` | 서버 이미지 주소 만들기, 프로필 사진 줄여서 올리기 |

---

## 7. customer 모듈

### 7.1 data

| 파일 | 역할 |
|---|---|
| `data/repository/Repositories.kt` | `AuthRepository`, `ProductRepository`, `ServerCartRepository`, `AddressRepository`, `OrderRepository`, `ReviewRepository`, `MemberRepository` 인터페이스 |
| `data/remote/RemoteRepositories.kt` | Retrofit 구현 7개 |
| `data/fake/FakeRepositories.kt`, `FakeServiceFee.kt` | `FakeData`(가상 매장·상품·주문)와 Fake 구현 7개. 미리보기·스냅샷·테스트용 |
| `data/cart/Cart.kt` | 회원별 장바구니. Room `cart_item`(못 보낸 변경은 `dirty`), `CartRepository` 는 폰에 먼저 쓰고 뒤에서 서버 `api/cart` 와 맞춘다. 새 상품은 100가지(`CartRule.MAX_KINDS`)까지 담고, 주문은 `placeOrder` 로 보내 성공하면 주문한 상품을 사본에서 바로 지운다(서버가 자기 장바구니에서 뺀다) |
| `data/CartQuote.kt` | 장바구니가 바뀔 때마다 서버 견적을 받아 금액 표시. 견적이 실패하면 사유(`CartSummary.error`)를 주고, 주문 한도를 넘었으면 주문 버튼을 막는다(`orderBlocked`) |
| `data/groupbuy/GroupBuy.kt` | 소분 구매 모델과 `GroupBuyRepository` |
| `data/remote/RemoteGroupBuyRepository.kt`, `data/fake/FakeGroupBuyRepository.kt` | 소분 구매 실제·가짜 구현 |
| `data/Reorder.kt` | 재주문: 지난 주문 품목을 장바구니에 다시 담기, 지금 팔지 않는 상품 수 알림 |
| `data/Wishlist.kt` | 찜 내역. 앱 메모리에만 둔다(서버 찜 API 와는 아직 연결하지 않음) |
| `data/SavedAddress.kt` | 저장된 배송지 표시용 모델 |
| `data/StoreSelection.kt` | 현재 선택 매장(메모리) |
| `data/location/` | `AddressLocator`(주소 → 좌표, Geocoder), `MyLocation`(거리 표시용 내 위치, 서버로 보내지 않음), `StoreSearch`(가까운 매장·거리) |
| `di/RepositoryModule.kt` | Fake ↔ Remote 교체 지점 (현재 Remote) |

### 7.2 navigation · ui

| 파일 | 화면 / 역할 |
|---|---|
| `navigation/CustomerNavigation.kt` | `customerGraph()` — 고객 화면 연결 |
| `navigation/GroupBuyRoutes.kt`, `MyRoutes.kt` | core `Route` 에 없는 화면: SmallCart, SmallCheckout, SplitOrder, Wishlist, ReorderReview |
| `ui/main/CustomerMainScreen.kt` | 하단 탭 5개(홈·상품 둘러보기·AI 장보기·소분 구매·마이) |
| `ui/auth/AuthScreens.kt` | 로그인(고객·쇼퍼 탭), 고객 회원가입(이메일·닉네임 확인) |
| `ui/auth/FindAccountScreens.kt` | 아이디 찾기, 비밀번호 재설정(인증번호), 쇼퍼 지원 안내 |
| `ui/auth/PostcodeSearchDialog.kt` | 우편번호 검색 |
| `ui/store/` | 매장 선택 화면. 카카오 지도(`StoreMap`, `StaticMap`)를 확대·축소하고 끌어서 옮긴다. 키가 없으면 약도 |
| `ui/home/HomeScreen.kt` | 홈: 매장 상단바, 검색창, AI 배너, 카테고리, 인기 상품, 장바구니 바 |
| `ui/home/ProductSearchScreen.kt` | 상품 검색과 최근 검색어(메모리). 검색어는 50자까지(`ProductSearchRule`, 서버 한도와 같다) |
| `ui/category/CategoryScreen.kt`, `ProductSort.kt` | 상품 둘러보기: 카테고리 칩, 정렬, 목록·격자 보기 |
| `ui/product/ProductDetailScreen.kt`, `ProductImages.kt` | 상품 상세: 사진, 가격, 평점, AI 후기 3줄 요약 카드(A02 결과 표시만), 후기 목록(정렬, 4줄을 넘는 후기는 줄이고 "더 보기"), 찜, 담기 |
| `ui/product/ReviewReport.kt` | 상품평 신고: 후기 행의 점 세 개 메뉴(`ReportableReviewRow`), 사유 선택 창(`ReviewReportDialog`), 창 상태(`ReviewReportUi`). 보내기는 `ProductDetailViewModel.submitReport` |
| `ui/review/ReviewEditScreen.kt` | 후기 쓰기·고치기. 서버가 준 쓰기·고치기 기한을 알려 주고, 고치기 기한이 지난 글은 읽기와 삭제만 된다. 본문은 1,000자·20줄까지이고 보내기 전에 `ReviewRule` 로 줄을 정리한다 |
| `ui/cart/CartScreen.kt` | 장바구니: 수량 변경·삭제·선택, 합계는 서버 견적 값 |
| `ui/order/CheckoutScreen.kt`, `AddressPicker.kt` | 주문서: 배송지 고르기·추가·삭제·기본 지정, 견적, 주문 생성. 20km 밖이면 사유 표시 + 결제 버튼 비활성 |
| `ui/order/CheckoutSchedule.kt`, `DeliveryTime.kt` | 배송 날짜(달력)와 시간(11:00~20:00, 3시간 뒤부터) 고르기 |
| `ui/order/OrderScreens.kt` | 주문내역, 주문 상세(상태 안내 → `OrderStepper` → 배달 현황 막대 → 품목 → 금액). FCM 과 10초 재조회, PLACED일 때만 취소 |
| `ui/order/DeliveryCompletedScreen.kt` | 배달 완료 화면: 문 앞 사진, 받은 품목, 후기 쓰기 |
| `ui/order/OrderActions.kt`, `ReorderReviewScreen.kt` | 재주문 버튼과 담기 전 확인 화면, 후기 버튼과 쓰기 기한 안내(서버가 준 `reviewableUntil`·`reviewable` 을 그대로 쓴다. 기한이 지난 안 쓴 품목은 버튼을 숨긴다) |
| `ui/groupbuy/GroupBuyTab.kt`, `GroupBuyUi.kt` | 소분 구매 탭: 방 목록(필터·상태 배지), 방 만들기, 방 상세, 수량 선택, 수정·나가기·삭제 |
| `ui/groupbuy/SmallOrderScreens.kt`, `SplitOrderScreen.kt` | 소분 장바구니·주문서, 접수된 소분 주문 화면 |
| `ui/notification/NotificationScreen.kt` | 알림함. 열면 모두 읽음, 알림마다 삭제, 주문 알림을 누르면 주문 상세 |
| `ui/mypage/MyPageScreen.kt`, `NicknameEditScreen.kt` | 마이: 프로필 사진, 등급·Stamp, 주문내역, 찜, 알림함, 이용 매장, 로그아웃. 닉네임 변경 |
| `ui/mypage/AccountScreens.kt` | 내 정보 수정(이름·휴대폰 번호)과 회원 탈퇴(비밀번호 확인 → 확인 창). 쇼퍼도 마이 탭에서 같은 화면을 연다. 탈퇴하면 세션과 장바구니 사본을 지우고 로그인 화면으로 간다 |
| `ui/wishlist/WishlistScreen.kt` | 찜 내역(해제와 실행 취소) |
| `ui/ai/AiShoppingRoute.kt` | `AiCartViewModel`: AI 후보를 회원의 장바구니에 담는다. ai 모듈의 `AiShoppingScreen`을 감쌈 |
| `ui/common/Display.kt` | 표시 변환("누적 1,204개 주문", 상태 문구) |
| `ui/product/ProductScreens.kt` | 비어 있는 파일(지워도 된다) |

---

## 8. ai 모듈 (A01 온디바이스 AI)

### 8.1 처리 순서

```mermaid
flowchart LR
    Sync[카탈로그 동기화<br/>GET api/catalog?version=] --> Guard[InputGuard<br/>200자·주입·무관 요청]
    Guard --> Intent{의도 파악<br/>LLM 1회, 못 하면 규칙 사전}
    Intent -->|잡담·질문| Reply[검사한 답변]
    Intent -->|추천| RAG[ProductRetriever<br/>슬롯별 키워드 검색]
    RAG --> Pick{모델 있음?}
    Pick -->|예| LLM[후보표에서 LLM 1회 선택]
    Pick -->|아니오 또는 형식 오류 3회| Rule[RuleBasedRecommender]
    LLM --> Validate[OutputValidator]
    Rule --> Validate
    Validate --> UI[AiShoppingScreen<br/>후보 카드 · 예산 · 담기]
```

추천은 0~5개(관련 상품이 없을 때만 0)다. 예산이 남으면 최대 15개까지 채우고 화면에는 처음 5개만 보인다. 대화 내용은 기기 메모리에만 있다.

### 8.2 harness (순수 Kotlin, Android 의존 없음)

| 파일 | 역할 |
|---|---|
| `ShoppingAgent.kt` | 하네스 본체(의도 파악 → 검색 → 1회 선택). 후속 요청("다른 거", "더 저렴하게", "다시 추천", "과일 추가")과 세션 기억 |
| `Models.kt` | `CatalogItem`, `Constraints`(예산·기간·인원), `RawCandidate`(모델 출력), `Candidate`(검증 통과), `Slot` |
| `InputGuard.kt` | 200자 제한, 프롬프트 주입 거절, 장보기와 무관한 요청 거절, 알 수 없는 말은 되묻기 |
| `ConstraintExtractor.kt` | 정규식으로 예산·기간·인원 추출 |
| `ShoppingPlanner.kt`, `ShoppingDictionary.kt` | 요청을 채울 칸(슬롯)으로 바꾸는 규칙 사전(제외·유사·제철·어울림·상황) |
| `RelatedGoods.kt`, `SeasonCalendar.kt` | 비슷한 상품 묶음, 달별 제철 재료 |
| `AllergyGuard.kt`, `AvoidedGoods.kt` | 알레르기를 말한 고객에게 넓게 빼고 포장 확인 안내, "고기는 빼고" 같은 제외 |
| `ProductRetriever.kt`, `KoreanText.kt` | 키워드 하이브리드 검색(이름·태그·카테고리·2-gram × IDF, 동의어), 한국어 정규화 |
| `PromptBuilder.kt` | Gemma 프롬프트 조립 |
| `ModelOutput.kt` | 모델 출력 파서. 잡담이나 코드 펜스가 섞여도 첫 JSON 객체만 읽고, 형식이 틀리면 `ModelFormatException` |
| `ModelTextGuard.kt` | 모델이 쓴 문장 검사. 숫자가 든 문장과 앱이 지킬 수 없는 약속은 버린다 |
| `OutputValidator.kt` | 없는 상품 제거 → 수량 범위 → 중복 합치기 → 이름·가격을 카탈로그 값으로 → 예산 초과 시 뒤에서부터 제거 |
| `RuleBasedRecommender.kt` | 규칙 기반 선택: 슬롯당 1개씩 돌아가며 예산 안에서 고른다. 전체 인기 상품으로 채우지 않는다 |
| `LlmEngine.kt` | `LlmEngine` 인터페이스, `NoModelEngine` |

### 8.3 data · engine · di · ui

| 파일 | 역할 |
|---|---|
| `data/CatalogEntity.kt`, `CatalogDao.kt`, `AiDatabase.kt` | Room `catalog_cache` + 버전. 전체 교체는 트랜잭션 |
| `data/CatalogRepository.kt` | 동기화. 보내는 값은 캐시 버전 하나. 304 면 스킵, 네트워크 오류면 캐시로 계속 |
| `engine/LiteRtLmEngine.kt` | 온디바이스 LLM 엔진(`.litertlm` 모델). 모델은 APK 에 넣지 않고 앱 외부 파일 폴더 `llm` 에 둔다. 없으면 `isAvailable()=false` → 규칙 기반 |
| `di/AiModule.kt` | `AiDatabase`·`CatalogDao` 제공, `LlmEngine` ← `LiteRtLmEngine` |
| `ui/AiShoppingViewModel.kt` | 화면 상태(메시지·후보·선택·예산·오프라인 여부·오류), 동기화 후 `ShoppingAgent` 생성. 추론은 메인 스레드 밖 |
| `ui/AiShoppingScreen.kt` | 개인정보 안내, 예시 요청, 말풍선, 로딩, 후보 카드(체크), 예산 카드, 후속 요청 칩, 입력창, 장바구니 바 |

---

## 9. shopper 모듈

### 9.1 data · di · navigation

| 파일 | 역할 |
|---|---|
| `data/repository/ShopperRepository.kt` | 조회(대기 주문·내 주문·상세·프로필·정산)와 동작(`accept`, `arrive`, `pick`, `soldOut`, `saveReceiptSummary`, `pay`, `depart`, `doorDelivered`). 동작은 서버가 바꾼 주문을 돌려줌 |
| `data/remote/RemoteShopperRepository.kt` | Retrofit 구현. 회원권·문 앞 사진은 multipart, 영수증은 숫자만 JSON. 서버가 준 주문이 배송 중이면 위치 보내기를 켠다 |
| `data/repository/SplitDeliveryRepository.kt`, `data/remote/RemoteSplitDeliveryRepository.kt` | 소분 구매 배달. 따로 있는 API 가 아니라 쇼퍼 주문 응답의 `splitRoom` 을 방 단위로 묶는다 |
| `data/repository/ShopperSignupRepository.kt` | 쇼퍼 가입에 쓰는 인증 API. 구현은 app 모듈의 어댑터 |
| `data/fake/` | 가짜 구현과 가상 데이터(미리보기·스냅샷·테스트용) |
| `di/ShopperRepositoryModule.kt` | Fake ↔ Remote 교체 지점 (현재 Remote) |
| `di/ReceiptReaderModule.kt` | 기기 OCR 은 항상 ML Kit |
| `navigation/ShopperNavigation.kt` | `shopperGraph()` — ShopperPending, ShopperMembership, ShopperHome, ShopperSettlement, ShopperCompletedDeliveries, ShopperOrder, ShopperReceipt |

### 9.2 device · receipt · membership

| 파일 | 역할 |
|---|---|
| `device/DeviceActions.kt` | 전화 걸기, 권한 확인, 현재 위치, 사진 JPEG 변환(회전 보정·크기 줄이기), 시스템 카메라 촬영 |
| `device/ReceiptCamera.kt` | 영수증 촬영용 CameraX. 원본은 저장하지 않는다 |
| `device/MlKitReceiptReader.kt` | A03 OCR: ML Kit 한국어(번들 모델, 네트워크 없이 동작) |
| `device/StoreGeofence.kt`, `GeofenceArrivalReceiver.kt`, `StoreArrival.kt`, `StoreLocations.kt` | 매장 지오펜스(반경 200m)에 들어오면 "매장에 도착했어요" 알림. 장보기 시작은 쇼퍼가 누르고 서버가 좌표를 다시 검증한다 |
| `device/DeliveryLocation.kt`, `DeliveryLocationService.kt` | 배송 중 10초마다 위치를 서버로 보내는 포그라운드 서비스. 서버가 배송 중인 주문이 없다고 답하면 꺼진다 |
| `receipt/ReceiptParser.kt`, `ReceiptMatcher.kt` | 영수증 줄(품목·수량·금액·할인·합계) 읽기, 주문 품목과 이름·수량으로 대조 |
| `receipt/PhotoQuality.kt`, `OcrPrivacy.kt` | 흐리거나 글자가 작은 사진은 다시 찍게 하고, 회원번호·카드번호는 분석 전에 뺀다 |
| `receipt/ReceiptReader.kt` | 글자 읽기 인터페이스(영수증, 회원권 뒷면 공용) |
| `membership/` | 회원권 카드 촬영 안내 틀 크기(`CardGuideSpec`), 앞·뒷면 확인(`MembershipCardVerifier`), 촬영 단계(`CardCapture`) |
| `AndroidManifest.xml` | CAMERA, 위치(FINE·COARSE·BACKGROUND), 포그라운드 서비스(위치) 권한, 지오펜스 receiver, FileProvider |

### 9.3 ui

| 파일 | 화면 / 역할 |
|---|---|
| `ui/main/ShopperMainScreen.kt` | 하단 탭 4개: 오늘 주문 / 새 배송(수락 전 주문) / 배달(수락한 뒤의 장보기·배달) / 마이 |
| `ui/main/ShopperTabs.kt`, `SplitDeliveryViewModel.kt` | 배달 탭(일반 주문과 소분 구매), 마이 탭(프로필, 회원권 상태, 완료한 배달, 정산, 설정) |
| `ui/main/MembershipNotice.kt` | 마이 탭의 회원권 안내 문구: 만료가 가까울 때의 갱신, 갱신 심사 중·반려, 승인 취소 예정. 서버 값(`canSubmit`·`renewal`·`revocation`)을 문구로만 바꾼다 |
| `ui/home/ShopperHomeScreen.kt` | "오늘 주문" 탭과 "새 배송" 탭 본문, 공용 `OrderCard` |
| `ui/order/ShopperOrderScreen.kt` | 주문 진행 화면: 상태 안내, 매장 도착 카드, 구역별 품목 체크리스트(담음·품절, 수량 2개 이상은 확인 팝업), 소분 주문의 배송지 순서, 금액, 배송지(전화·길 찾기), 상태별 하단 버튼 |
| `ui/receipt/ReceiptScreen.kt` | 영수증 흐름: 촬영·갤러리 → 사진 모음 → 기기 OCR·대조 결과(금액 수정, 일부 누락이면 다시 찍기) → 결제 완료 → 배송 출발. 결제할 때 숫자 3가지만 서버에 저장하고(실패해도 결제는 진행) 사진은 보내지 않는다 |
| `ui/signup/` | 쇼퍼 회원가입: 정보 입력 + 회원권 카드 촬영 + 가입 신청 |
| `ui/membership/` | 회원권 인증 화면: 카드 앞·뒷면 촬영, 기기 확인, 서버 제출 |
| `ui/pending/ShopperPendingScreen.kt` | 승인 대기·반려·만료·승인 취소 화면. 서버 `GET api/shoppers/membership` 의 status 로만 나눈다 |
| `ui/settlement/SettlementScreen.kt` | 정산 내역(하루·1주일·한 달). 서버가 계산한 배달비를 보여 준다 |
| `ui/completed/CompletedDeliveriesScreen.kt` | 완료한 배달. 소분 방은 한 줄 |
| `ui/common/ShopperUi.kt`, `SplitRooms.kt`, `OrderPaging.kt` | 시각·구역 표시 변환, 같은 방의 주문을 한 줄로 합치기, 주문 목록 끝에서 다음 묶음 이어 붙이기 |

---

## 10. API 목록

앱 Retrofit 인터페이스(`core/network/api`)가 부르는 API 는 65개다. 경로와 필요한 로그인은 `docs/BigCart 개발 명세서.md` 9장 표와 같다.

| 구분 | 인터페이스 | 개수 |
|---|---|---|
| 인증 | `AuthApi` | 10 |
| 회원·알림 | `MemberApi` | 8 |
| 매장·상품 | `ProductApi` | 3 |
| 후기 | `ReviewApi` | 6 |
| 장바구니 | `CartApi` | 3 |
| 배송지 | `AddressApi` | 5 |
| 주문 | `OrderApi` | 5 |
| 소분 구매 | `SplitRoomApi` | 9 |
| 카탈로그 | `CatalogApi` | 1 |
| 쇼퍼 | `ShopperApi` | 15 |

서버에는 있지만 앱이 아직 부르지 않는 API:

- `GET api/wishlist`, `PUT·DELETE api/wishlist/{productId}`: 찜은 앱 메모리에만 있다.
- `GET api/delivery-slots`: 배송 날짜와 시간은 앱이 같은 규칙으로 만든다.
- `DELETE api/members/me/profile-image`

---

## 11. 테스트

실행: `./gradlew testDebugUnitTest`, 화면 PNG: `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug`

| 모듈 | 테스트 | 내용 |
|---|---|---|
| app | `AuthBackedShopperSignupRepositoryTest` | 쇼퍼 가입용 인증 어댑터 |
| core | `util/` 아래 `NameMaskerTest`, `PlainTextRuleTest`, `JwtTest`, `DeliveryLabelTest`, `DeliveryMarkersTest`, `ProfileImageTest` | 이름 가리기, 한 줄 글자 칸 규칙, 회원 id 읽기, 배송 문구, 막대 위치 |
| core | `fcm/FcmEventTest` | 푸시가 지금 로그인한 회원 앞으로 온 것인지 |
| core | `network/` 아래 `ApiContractTest`, `CartApiTest`, `AddressApiTest`, `SplitRoomApiTest`, `ShopperLocationApiTest`, `ShopperSettlementApiTest`, `ReviewApiTest` | 서버 응답 모양과 DTO 가 맞는지 |
| core | `network/ReviewRuleTest` | 후기 본문 정리(탭·보이지 않는 글자 거르기, 빈 줄 줄이기, 줄 수)와 기한 날짜 문구 |
| core | `network/ProductSearchRuleTest` | 상품 검색어를 50자까지만 남기는 것(이모지 한가운데에서 자르지 않기) |
| ai | `harness/` 아래 `InputGuardTest`, `ConstraintExtractorTest`, `OutputValidatorTest`, `ModelOutputParserTest`, `ModelTextGuardTest`, `ProductRetrieverTest`, `KoreanTextTest`, `ShoppingPlannerTest`, `RuleBasedRecommenderTest`, `ShoppingAgentTest` | 하네스 단계별 순수 로직 |
| ai | `AllergyGuardTest`, `AllergyDialogueTest`, `AvoidedGoodsTest`, `AskBackTest`, `CheaperTest`, `IntentChatTest`, `ConversationScenarioTest`, `FlexibleRequestTest`, `RecommendRequestTest`, `ModelSelectionTest` | 알레르기·제외·되묻기·"더 저렴하게"·이어지는 대화 |
| ai | `EvalRequestsTest`(+ `resources/eval_requests_v1.txt` 고정 요청 20개) | 프롬프트를 바꿀 때 결과 기록 |
| ai | `ui/AiShoppingScreenshotTest` | AI 장보기 화면 스냅샷 |
| customer | `CartSyncTest`, `CartDaoTest`, `CartSelectionTest`, `CartImageTest`, `QuantityInputTest` | 회원별 장바구니와 서버 동기화, Room DAO |
| customer | `CheckoutViewModelTest`, `CheckoutAddressTest`, `CheckoutCalendarTest`, `DeliveryTimeTest`, `FakeQuoteFeeTest` | 주문서, 배송지, 배송 날짜·시간 |
| customer | `OrderDetailPollingTest`, `DeliveryCompletedTest`, `PastOrderFeaturesTest`, `ItemBadgeTest` | 10초 재조회, 배달 완료, 재주문·후기 버튼, 후기 쓰기·고치기 기한(버튼 숨김, 고치기 기한이 지난 글은 삭제만) |
| customer | `GroupBuyCreateTest`, `GroupBuyRefreshTest`, `RemoteGroupBuyRepositoryTest`, `RoomFilterTest`, `SplitOrderTest` | 소분 구매 |
| customer | `AuthFlowViewModelTest`, `MyPageViewModelTest`, `NotificationViewModelTest`, `HomeUnreadDotTest`, `HomeSearchKeywordTest`, `AiCartViewModelTest` | 로그인·가입, 마이, 알림, 홈 검색어 길이 한도, AI 후보 담기 |
| customer | `StoreSelectTest`, `ProductSortTest`, `CategoryTabStateTest`, `RecentSearchesTest`, `ProductDetailReviewsTest`, `ReviewReportTest`, `ProductImagesTest` | 매장 선택, 정렬, 검색, 상품 상세, 상품평 신고 |
| customer | `CustomerScreenshotTest` 외 스냅샷 테스트 6개 | 고객 화면 스냅샷 |
| shopper | `ShopperActionsTest`, `ShopperTabsTest`, `SplitDeliveryTest` | 쇼퍼 버튼 동작, 탭, 소분 배달 |
| shopper | `ReceiptParserTest`, `ReceiptMatcherTest`, `TiltedReceiptTest` | 영수증 읽기와 대조 |
| shopper | `MembershipVerifyTest`, `MembershipCardReaderTest`, `MembershipSubmitTest`, `MembershipNoticeTest`, `CardGuideSpecTest`, `ShopperSignupViewModelTest` | 회원권 카드 확인과 쇼퍼 가입, 갱신·승인 취소 안내 |
| shopper | `StoreLocationsTest`, `GeofenceIdsTest`, `DeliveryLocationReporterTest` | 매장 거리, 지오펜스, 위치 보내기 |
| shopper | `ShopperScreenshotTest`, `ShopperLongNameScreenshotTest`, `ShopperSignupScreenshotTest` | 쇼퍼 화면 스냅샷 |

스냅샷 PNG는 각 모듈 `src/test/snapshots/images`, 피그마 비교표는 `docs/ui-compare/README.md`.

---

## 12. 남은 TODO

코드에서 `TODO`로 검색한다(48곳). `TODO(B-서버)` 18곳과 `TODO(명세 9장)` 15곳은 서버를 기다리던 때의 표시로, 서버가 이미 열린 자리도 섞여 있어 확인하고 지워야 한다.

- 찜 내역을 서버 `api/wishlist` 에 연결하기 (`data/Wishlist.kt`).
- 상품 정렬 값을 서버가 받게 되면 맞추기 (`ui/category/ProductSort.kt`).
- `ApiErrorCode` 에 `TOO_MANY_REQUESTS` 추가. 지금은 429 를 "잠시 후 다시 시도해 주세요"로 보여 준다.
- 선택 매장과 최근 검색어를 앱을 다시 켜도 남기려면 DataStore 로 옮기기.
- `TODO(A01)`: 임베딩 검색을 같은 평가셋으로 비교하기.
- 기타: 다크 테마, 빈 파일 `ProductScreens.kt` 삭제.
