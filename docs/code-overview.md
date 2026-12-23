# BigCart Android 코드 정리

> 기준: `D:\final_project_8\android` 작업 폴더, 2026-12-14 시점(커밋 전 변경 포함: 피그마 UI 반영, 쇼퍼 하단 탭, 영수증·품절 흐름, AI 담기, 픽업존 제거).
> 코드는 수정하지 않고 읽어서 정리한 문서다. 코드 전문은 각 파일을 참고한다.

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

- **기술**: Kotlin 2.2.21 · Jetpack Compose(Material 3) · Hilt · Navigation Compose(type-safe route) · Room · DataStore · Retrofit 3 + kotlinx.serialization · OkHttp 5 · FCM · CameraX · Paparazzi(스냅샷).
- **모듈 5개**

| 모듈 | 하는 일 |
|---|---|
| `app` | Application, MainActivity, 전체 NavHost(자동 로그인·역할별 홈 분기) |
| `core` | 경로(Route), Retrofit API·DTO, 오류 코드, 토큰 저장소, 디자인 시스템, FCM, 공통 유틸 |
| `customer` | 고객 앱: 로그인·회원가입, 홈, 카테고리, 상품 상세, 장바구니(서버 + Room 사본), 주문서, 주문내역·상세, 알림함, 마이, AI 장보기 진입 |
| `ai` | A01 온디바이스 AI 하네스, 카탈로그 캐시(Room), AI 장보기 화면 |
| `shopper` | 쇼퍼 앱: 하단 탭 4개, 주문 진행(수락→도착→장보기→영수증→결제→배송→완료), 영수증 촬영·대조, 문 앞 배달 사진, 승인 대기 |

- **의존 방향**: `app → customer → ai → core`, `app → shopper → core`
- **역할**: 앱 화면과 버튼 동작·API 연결·기기 기능은 A(국가희), 서버·A02·A03 서버 처리는 B(박도형). 서버를 기다리는 자리는 `TODO(B-서버)`.

```
android/
├─ app/        BigCartApp, MainActivity, navigation/BigCartNavHost
├─ core/       datastore, designsystem, di, fcm, model, navigation, network(api·dto), util
├─ customer/   data(cart·fake·remote·repository), di, navigation, ui(ai·auth·cart·category·common·home·main·mypage·notification·order·product)
├─ ai/         data(Room 캐시), di, engine(MediaPipe), harness(순수 Kotlin), ui
└─ shopper/    data(fake·remote·repository), device(카메라·위치·전화), di, navigation, ui(common·home·main·order·pending·receipt)
```

---

## 2. 빌드 설정과 버전

| 파일 | 내용 |
|---|---|
| `settings.gradle.kts` | 저장소(google·mavenCentral), 모듈 5개 include, 프로젝트명 BigCart |
| `build.gradle.kts` (루트) | 플러그인 버전 선언만 |
| `gradle/libs.versions.toml` | 버전 카탈로그. 팀 PC Android Studio 2026.1.4(내장 JBR 25) 이하로 고정 |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle 9.1.0 (JBR 25에서 실행되는 최소 버전) |
| `*/build.gradle.kts` | 모듈별 의존성. `app`은 `google-services.json`이 있을 때만 FCM 플러그인 적용 |

주요 버전: AGP 8.13.0 · Kotlin 2.2.21 · KSP 2.2.21-2.0.5 · Hilt 2.57.2 · Compose BOM 2025.10.01 · Navigation 2.9.5 · Room 2.8.3 · Retrofit 3.0.0 · OkHttp 5.2.1 · CameraX 1.5.0 · Paparazzi 2.0.0-alpha02 (alpha05 이상은 AGP 8.13과 충돌).

서버 주소는 `android/local.properties`의 `bigcart.baseUrl` (기본 `http://10.0.2.2:8080/`).

---

## 3. 아키텍처 원칙

코드 전체에 반복되는 규칙이다.

1. **앱은 금액을 계산하지 않는다.** 장바구니·주문서 금액은 서버 견적(`POST api/orders/quote`) 값, 주문 상세·쇼퍼 화면 금액은 서버 주문 응답 값만 표시한다. 예외: AI 장보기 후보의 합계·예산 사용률(카탈로그 가격 기준, "실제 결제 금액은 주문서에서 확인" 문구 함께 표시).
2. **앱은 상태를 전이하지 않는다.** 주문 status(`PLACED → ASSIGNED → SHOPPING → PAID → DELIVERING → COMPLETED`, `CANCELED`)는 서버가 바꾸고, 앱은 서버가 돌려준 주문을 다시 그린다.
3. **화면 = ViewModel + Repository 인터페이스.** 저장소는 `Fake*`(서버 없이 전체 흐름 확인)와 `Remote*`(Retrofit) 두 구현이 있고, DI 모듈의 `@Binds` 한 줄로 교체한다.
   - 고객: `customer/di/RepositoryModule.kt`
   - 쇼퍼: `shopper/di/ShopperRepositoryModule.kt`
4. **모든 저장소 메서드는 `Result<T>`.** `core/network/ApiResult.kt`의 `apiCall {}`이 서버 오류 본문을 `ApiErrorCode`로 바꾸고, 화면은 `code.message`를 토스트·오류 문구로 보여 준다.
5. **화면 상태**: `UiState<T>` = `Loading / Success / Error` (`core/designsystem/CommonUi.kt`).
6. **화면은 "상태 없는 본문(Content)"과 "ViewModel 연결(Screen)"로 나눈다.** Content는 미리보기·Paparazzi 스냅샷에서 그대로 그린다.
7. **실시간 갱신은 FCM으로만.** 폴링 없음. `FcmEventBus`를 화면이 구독하다가 자기 주문 이벤트가 오면 재조회한다.
8. **AI 대화는 기기 밖으로 나가지 않는다.** A01이 서버에 기대는 것은 카탈로그 동기화(`GET api/catalog?version=`) 하나뿐.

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
    Login -->|로그인 성공, role로 분기| CustomerHome & ShopperPending & ShopperHome
```

- 분기 함수: `app/navigation/BigCartNavHost.kt`의 `homeFor(role, approved)`.
- 가짜 로그인: 아무 이메일 + 4자 이상 비밀번호 → 고객 홈. `shopper*` 이메일 → 쇼퍼 홈, `pending*` 이메일 → 승인 대기.

### 4.2 고객

```mermaid
flowchart LR
    subgraph CustomerHome[CustomerHome 하단 탭 5개]
      Home[홈] --- Category[카테고리] --- AI[AI 장보기] --- Orders[주문내역] --- My[마이]
    end
    Home --> ProductDetail
    Category --> ProductDetail
    Home -->|플로팅 장바구니 바| Cart
    AI -->|장바구니 확인| Cart
    ProductDetail -->|담기| Cart
    Cart --> Checkout --> OrderDetail
    Orders --> OrderDetail
    Notifications --> OrderDetail
    OrderDetail -->|주문내역으로| Orders
```

- 탭 화면은 `CustomerMainScreen` 안에서 바뀌고, 상세·장바구니·주문서·주문 상세·알림함은 NavHost로 그 위에 쌓인다.
- 주문 상세에서 "주문내역" 탭으로 돌아갈 때는 `CustomerHome` 백스택의 `savedStateHandle[REQUESTED_TAB]`에 탭 이름을 남긴다.

### 4.3 쇼퍼

```mermaid
flowchart TD
    ShopperHome[쇼퍼 메인 하단 탭: 오늘 주문 · 피킹 · 배달 · 마이] --> ShopperOrder
    ShopperOrder -->|PLACED: 주문 수락| ShopperOrder
    ShopperOrder -->|ASSIGNED: 매장 도착 · 장보기 시작 위치 전송| ShopperOrder
    ShopperOrder -->|SHOPPING: 담음 / 품절 확인 팝업| ShopperOrder
    ShopperOrder -->|모든 품목 처리 후: 영수증 사진 추가| Receipt[ShopperReceipt]
    Receipt -->|촬영/갤러리 → 인식 → 금액 수정 → 결제 완료 → 배송 출발| ShopperOrder
    ShopperOrder -->|PAID: 배송 출발| ShopperOrder
    ShopperOrder -->|DELIVERING: 문 앞 사진 찍고 배달 완료| ShopperOrder
```

쇼퍼 주문 화면 하단 버튼(`ShopperOrderScreen.kt`의 `BottomBar`):

| 서버 status | 버튼 | 동작 |
|---|---|---|
| PLACED | 주문 수락 | `accept` |
| ASSIGNED | 매장 도착 · 장보기 시작 | 위치 권한 → 현재 위치(최대 5초) → `arrive` (실패해도 좌표 없이 전송, 판단은 서버) |
| SHOPPING | 영수증 찍기(비활성) / 영수증 사진 추가 | PENDING 품목이 남아 있으면 비활성, 없으면 영수증 화면으로 |
| PAID | 배송 출발 | `depart` |
| DELIVERING | 문 앞 사진 찍고 배달 완료 | 카메라 권한 → 시스템 카메라 → `doorDelivered` |
| COMPLETED / CANCELED | 목록으로 | 뒤로 |

---

## 5. app 모듈

| 파일 | 역할 |
|---|---|
| `BigCartApp.kt` | `@HiltAndroidApp` Application |
| `MainActivity.kt` | Compose 진입점. 알림 권한(POST_NOTIFICATIONS) 요청 후 `BigCartTheme { BigCartNavHost() }` |
| `navigation/BigCartNavHost.kt` | `SessionViewModel`(TokenStore 보유), `homeFor(role, approved)`, `resetTo(route)`(백스택 비우고 이동). Splash에서 저장된 세션으로 자동 로그인, Login/Signup, `customerGraph`, `shopperGraph` 연결. 로그아웃 = 토큰 삭제 후 Login |

---

## 6. core 모듈

### 6.1 datastore

| 파일 | 역할 |
|---|---|
| `TokenStore.kt` | DataStore(`auth`)에 JWT·역할·승인 여부 저장. `session: Flow<Session?>`, `currentSession()`, `save()`, `clear()`. OkHttp 인터셉터가 동기로 읽도록 `cachedAccessToken()`을 메모리에 유지. 로그인·로그아웃·만료 때 앞 계정의 상단바 알림도 지운다 |

### 6.2 designsystem (Figma "BigCart — Android" Design System 기준)

| 파일 | 역할 |
|---|---|
| `Color.kt` | `BcColor`(Primary #2647D9, Accent, Navy, Surface, Line, Text, Sub, Success/Error/Info 계열, `Scrim` 등), `BcSpace`, `BcRadius` 토큰 |
| `Type.kt` | `BcType` 텍스트 스타일(title20/18, body15/14, caption, label, price, brand·marketing=Jua 글꼴), Material Typography 매핑 |
| `Theme.kt` | `BigCartTheme` (라이트만, 다크는 TODO) |
| `Catalog.kt` | `BcIcons`(피그마 Material Symbols 이름과 같은 아이콘 표), `ProductArt`(선 아이콘 + 파스텔 배경), `ProductVisual.category()/art()`(카테고리·상품명 키워드로 썸네일 선택) |
| `CommonUi.kt` | `Int.toWon()`(표시용 "12,300원"), `LoadingBox`, `ErrorBox`, `UiState` |
| `Components.kt` | 피그마 컴포넌트의 Compose 버전 (아래 표) |

`Components.kt` 주요 컴포넌트:

| 컴포넌트 | 설명 |
|---|---|
| `BcButton` (`Primary/Secondary/Text`) | 기본 버튼, 아이콘·비활성 지원 |
| `BcChip` | 알약형 선택 칩 |
| `StatusBadge` (`BadgeState`: 담음/품절/찾는 중/대기) | 품목 상태 배지 |
| `BcSearchBar` | 검색창 |
| `StoreTopAppBar`, `DetailTopAppBar`, `NotificationAction`, `IconBox` | 상단바 (매장형 / 상세형) |
| `CustomerTab`, `ShopperTab`, `CustomerBottomNavigation`, `ShopperBottomNavigation` | 하단 탭 (고객 5개 / 쇼퍼 4개) |
| `FloatingCartBar` | 하단 떠 있는 장바구니 바 (금액은 서버 quote 값만) |
| `ProductThumb`, `ProductCardGrid`, `ProductCardList`, `AddCartButton` | 상품 썸네일·카드·담기 버튼(담으면 초록 체크) |
| `ItemRow` | 주문/피킹 품목 카드, 아래쪽 `actions` 영역(담음·품절 버튼) |
| `OrderStepper` | 6단계 진행 카드 ("n / 6" + 번호 원) |
| `BcCard`, `NoticeCard`(`NoticeTone`), `SectionHeader`, `AmountLine` | 카드·안내 카드·섹션 제목·금액 줄 |
| `ContentState`, `ContentStateCard`, `SkeletonCard` | 빈 화면·오류·로딩 스켈레톤 |
| `BottomActionBar` | 화면 하단 고정 버튼 영역 |
| `BcBottomSheet`, `SheetResultHeader` | 딤 위 정적 바텀시트, 결과 시트 머리 |
| `BcTextField` | 토큰 입힌 입력칸 |

### 6.3 network

| 파일 | 역할 |
|---|---|
| `ApiResult.kt` | `ApiErrorCode`(이메일 중복, 로그인 실패, 권한, 주문 취소 불가, 배달 거리 초과, 매장 밖, 미처리 품목, 영수증 불일치, 상태 오류, 네트워크, 알 수 없음 + 사용자 문구), `ApiException`, `apiCall {}` (HttpException·IOException → ApiErrorCode) |
| `AuthInterceptor.kt` | 모든 요청에 `Authorization: Bearer {JWT}`. `TokenOwner` 가 붙은 요청(장바구니)은 지금 토큰이 그 회원 것일 때만 보낸다 |
| `api/AuthApi.kt` | 회원가입·이메일 중복 확인·로그인·로그아웃 |
| `api/ProductApi.kt` | 매장·상품 목록(페이지)·상품 상세 |
| `api/CartApi.kt` | 내 장바구니 조회·수량 정하기·빼기 |
| `api/AddressApi.kt` | 내 배송지 조회·추가·수정·삭제·기본 지정(최대 10개) |
| `api/OrderApi.kt` | 견적(quote)·주문 생성·내 주문·주문 상세·취소 |
| `api/MemberApi.kt` | 내 정보·FCM 토큰 등록·알림함(목록·모두 읽음·삭제) |
| `api/CatalogApi.kt` | A01 카탈로그(304 구분 위해 `Response`로 감쌈) |
| `api/ShopperApi.kt` | 쇼퍼 주문 목록·상세와 동작 API(수락·도착·담음·품절·영수증 숫자 저장·결제·출발·문 앞 배달). 경로는 추정 |
| `dto/AuthDto.kt` | `SignupRequest`, `EmailCheckResponse`, `LoginRequest`, `LoginResponse(accessToken, role, approved)`, `Role { CUSTOMER, SHOPPER }`, `FcmTokenRequest` |
| `dto/ProductDto.kt` | `StoreDto`, `ProductDto`, `ProductDetailDto`(A02 `reviewSummary` 포함), `ReviewSummaryDto`, `ReviewDto`, `PageResponse` |
| `dto/CartDto.kt` | `CartItemDto`, `CartQuantityRequest`, `CartRule`(수량 최대 999) |
| `dto/OrderDto.kt` | `OrderItemRequest`, `QuoteRequest/Response`, `CreateOrderRequest/Response`, `OrderSummaryDto`, `OrderDetailDto`, `OrderItemDto` |
| `dto/MemberDto.kt` | `MemberDto`, `NotificationDto`, `ErrorResponse` |
| `dto/CatalogDto.kt` | `CatalogResponse(version, items)`, `CatalogItemDto` |
| `dto/ShopperDto.kt` | `ShopperOrderSummaryDto`, `ShopperOrderDetailDto`, `ShopperOrderItemDto`(`receiptPrice` 포함), `ArriveRequest`, `ReceiptSummaryRequest(matchedCount, recognizedTotal, itemPrices)` |

### 6.4 그 밖

| 파일 | 역할 |
|---|---|
| `di/NetworkModule.kt` | Json(ignoreUnknownKeys), OkHttp(인터셉터·로깅), Retrofit(baseUrl = BuildConfig), 각 Api 제공 |
| `model/OrderStatus.kt` | `OrderStatus`(라벨 + 진행 단계 0~5, 취소 -1, `progressSteps`), `ItemStatus`(담기 전/담음/품절) |
| `navigation/Routes.kt` | `sealed interface Route` — Splash, Login, Signup, ShopperPending, ShopperHome, CustomerHome, ProductList, ProductDetail, Cart, Checkout, OrderList, OrderDetail, MyPage, Notifications, AiShopping, ShopperOrder, ShopperReceipt |
| `fcm/FcmEvents.kt` | `FcmType`(주문 상태 변경·품목 상태 변경·공지), `FcmEvent`(`isFor()`: 지금 로그인한 회원 앞으로 온 푸시인지), `FcmEventBus`(SharedFlow) |
| `fcm/BigCartMessagingService.kt` | FCM 수신 → 로그인한 회원 것이 아니면 버림 → `data["type"]` 분기 → 이벤트 버스 발행 + 알림 표시. 새 토큰은 서버에 등록 |
| `fcm/AccountNotifier.kt` | 상단바 알림 표시·삭제. 고객 알림은 하나로 합쳐 안 읽은 수(앱 아이콘 숫자)를 넣고, 쇼퍼 알림은 주문마다 따로 띄운다 |
| `fcm/NotificationChannels.kt` | 화면 맨 위 팝업으로 뜨는 주문 알림 채널(`order_popup`, 중요도 HIGH). FCM 알림과 쇼퍼 매장 도착 알림이 함께 쓴다 |
| `fcm/PushBroadcast.kt` | 푸시를 앱 안 broadcast 로 전달. 화면이 받으면 배너(`designsystem/PushBanner.kt`), 받는 화면이 없으면 시스템 팝업 |
| `util/NameMasker.kt` | 이름 마스킹("김민지" → "김*지" 형태) |
| `AndroidManifest.xml` | INTERNET, POST_NOTIFICATIONS, FCM 서비스, 네트워크 보안 설정 |
| `res/font/jua_regular.ttf` | 브랜드 글꼴 Jua (SIL OFL 1.1) |

---

## 7. customer 모듈

### 7.1 data

| 파일 | 역할 |
|---|---|
| `data/repository/Repositories.kt` | `AuthRepository`, `ProductRepository`, `OrderRepository`, `MemberRepository` 인터페이스 (명세 9장 API와 1:1) |
| `data/fake/FakeRepositories.kt` | `FakeData`(매장·상품·주문 가상 데이터)와 Fake 구현 4개. 견적 금액도 "서버가 줬다고 가정한 고정값" |
| `data/remote/RemoteRepositories.kt` | Retrofit 구현 4개. 로그인 성공 시 TokenStore 저장 후 고객의 안 읽은 알림을 소리 없이 다시 띄우고, 로그아웃 시 삭제. 모두 읽음 뒤에는 상단바 알림을 지운다 |
| `data/cart/Cart.kt` | 회원별 장바구니. Room `cart_item`(기본키 회원+상품, 못 보낸 변경은 `dirty`): `CartItemEntity`, `CartDao`, `CustomerDatabase`, `CustomerDatabaseModule`. `CartRepository`(add·setQuantity·decrease·remove·removeOrdered·requestSync)는 폰에 먼저 쓰고 뒤에서 서버 `api/cart` 와 맞춘다 |
| `data/CartQuote.kt` | `CartSummary(count, amount, updating)`, `Flow<List<CartItemEntity>>.quoted()` — 장바구니가 바뀔 때마다 서버 견적을 받아 금액 표시 |
| `data/StoreSelection.kt` | 현재 선택 매장 id (메모리, DataStore 이전은 TODO) |
| `di/RepositoryModule.kt` | Fake ↔ Remote 교체 지점 |

### 7.2 navigation · ui

| 파일 | 화면 / 역할 |
|---|---|
| `navigation/CustomerNavigation.kt` | `customerGraph()` — CustomerHome, ProductDetail, Cart, Checkout, OrderDetail, Notifications, OrderList, MyPage, AiShopping |
| `ui/main/CustomerMainScreen.kt` | 하단 탭 5개(홈·카테고리·AI 장보기·주문내역·마이) 전환. 홈 → 카테고리 선택 시 카테고리 탭으로 |
| `ui/auth/AuthScreens.kt` | `LoginViewModel`/`LoginScreen`(성공 시 role로 분기), `SignupViewModel`/`SignupScreen`(이메일 중복 확인) |
| `ui/home/HomeScreen.kt` | `HomeViewModel`(매장 선택·검색어·상품 로드·담기), 매장 상단바, 검색창, AI 배너, 카테고리 줄, 인기 상품, 플로팅 장바구니 바 |
| `ui/category/CategoryScreen.kt` | `CategoryViewModel`, 카테고리 칩 + 상품 목록(담기 버튼) |
| `ui/product/ProductDetailScreen.kt` | 기획서 ④ 상품 상세: 가격·단위 가격·평점, AI 후기 3줄 요약 카드(A02 결과 표시만), 후기, 장바구니 담기 |
| `ui/product/ProductScreens.kt` | 비어 있음(ProductDetailScreen.kt로 옮겨서 삭제해도 되는 파일) |
| `ui/cart/CartScreen.kt` | `CartViewModel`, 수량 +/- · 삭제, 합계는 서버 견적 값, 주문하기 |
| `ui/order/CheckoutScreen.kt` | `CheckoutViewModel`: 서버 배송지 목록에서 고르기·추가·삭제·기본 지정, 견적 새로 받기, 주문 생성(성공 시 주문한 상품을 장바구니에서 빼고 주문 상세로). 20km 밖이면 사유 표시 + 결제 버튼 비활성 |
| `ui/order/OrderScreens.kt` | `OrderListScreen`(주문내역 탭), `OrderDetailScreen`(기획서 ③ 실시간 주문 현황: 상태 배너 → 주문 번호·수령 방식 → `OrderStepper` → 품목 카드(배지) → 금액·환불액 → 하단 버튼). FCM 이벤트로 재조회, PLACED일 때만 취소 |
| `ui/notification/NotificationScreen.kt` | 알림함. 목록을 받은 직후 서버에 모두 읽음을 알린다. 홈으로 돌아오면 빨간 점이 꺼진다. 알림마다 삭제 버튼이 있고, 서버가 NOT_FOUND 를 줘도 이미 지운 것으로 보고 목록에서 뺀다. 주문 알림을 누르면 주문 상세 |
| `ui/mypage/MyPageScreen.kt` | 마이 탭: 마스킹된 이름, 주문내역·알림함·이용 매장 시트(매장 목록 + 20km 안내)·개인정보 처리 요약 시트·로그아웃 |
| `ui/ai/AiShoppingRoute.kt` | `AiCartViewModel`: AI 후보 담기 버튼 → 장바구니에 바로 추가(이미 있으면 수량 더하기), 토스트 안내. 하단 장바구니 바·목록에는 회원의 실제 장바구니와 서버 견적 금액을 넘긴다. ai 모듈의 `AiShoppingScreen`을 감쌈 |
| `ui/common/Display.kt` | `orderCountText()`("누적 1,204개 주문"), `ItemStatus.badge()`, `OrderStatus.headline()`, 6단계 라벨 |

---

## 8. ai 모듈 (A01 온디바이스 AI)

### 8.1 처리 순서

```mermaid
flowchart LR
    Sync[카탈로그 동기화<br/>GET api/catalog?version=] --> Guard[InputGuard<br/>200자·주입·무관 요청 거절]
    Guard --> Extract[ConstraintExtractor<br/>예산·기간·인원]
    Extract --> RAG[ProductRetriever<br/>로컬 검색]
    RAG --> LLM{모델 있음?}
    LLM -->|예| Tool[ShoppingAgent 도구 호출 루프<br/>searchProducts / addCandidate / finish, 최대 8회]
    LLM -->|아니오 또는 형식 오류 3회| Rule[RuleBasedRecommender]
    Tool --> Validate[OutputValidator]
    Rule --> Validate
    Validate --> UI[AiShoppingScreen<br/>후보 카드 · 예산 카드 · 담기]
```

### 8.2 harness (순수 Kotlin, Android 의존 없음)

| 파일 | 역할 |
|---|---|
| `Models.kt` | `CatalogItem`(이름·가격의 정답), `Constraints`(budget·days·people, `mergedWith`로 후속 요청에 이어 받음), `RawCandidate`(모델 출력, 믿지 않음), `Candidate`(검증 통과), `RecommendationSource { MODEL, RULE_BASED }` |
| `InputGuard.kt` | 200자 제한, 프롬프트 주입 거절, 장보기와 무관한 요청 거절(카탈로그 어휘 기준). `Result.Accepted(text, constraints)` / `Rejected(reason)` |
| `ConstraintExtractor.kt` | 정규식으로 예산("15만원")·기간("일주일")·인원("4인") 추출, 한글 숫자 파싱 |
| `ProductRetriever.kt` | 점수 = 이름 일치 3 + 키워드 2 + 카테고리 1, 동점은 인기순. 카테고리·최대 가격 필터 |
| `PromptBuilder.kt` | Gemma 프롬프트 조립(제약·검색 결과·도구 형식) |
| `ToolCall.kt` | `ToolCall`(SearchProducts·AddCandidate·Finish), `ModelOutputParser.parse()` — 잡담·```json 펜스가 섞여도 첫 JSON 객체만 읽음, 실패 시 `ModelFormatException` |
| `ShoppingAgent.kt` | 하네스 본체. `run(request)` → `Outcome.Rejected` 또는 `Outcome.Recommended(candidates, source, constraints, dropped)`. `estimatedTotal`, `budgetUsagePercent` 계산(카탈로그 가격 기준). 세션 제약 기억, `resetSession()` |
| `OutputValidator.kt` | 없는 상품 ID 제거 → 수량 범위 검사 → 중복 합치기 → 이름·가격을 카탈로그 값으로 덮어쓰기 → 예산 초과 시 뒤에서부터 제거. 버린 항목은 `Dropped(productId, reason)` |
| `RuleBasedRecommender.kt` | 폴백: 검색 결과를 인기순으로 예산 안에서 담기 |
| `LlmEngine.kt` | `LlmEngine` 인터페이스(`isAvailable`, `generate`), `NoModelEngine` |

### 8.3 data · engine · di · ui

| 파일 | 역할 |
|---|---|
| `data/CatalogEntity.kt`, `CatalogDao.kt`, `AiDatabase.kt` | Room `catalog_cache` + 버전 메타. `replaceAll()` 트랜잭션 |
| `data/CatalogRepository.kt` | `sync()` → `UPDATED / NOT_MODIFIED(304) / OFFLINE`(네트워크 오류면 캐시로 계속), `items()` |
| `data/FakeCatalogSeeder.kt` | 서버 없을 때 캐시가 비어 있으면 시드 상품 넣기 (서버 준비되면 제거) |
| `engine/MediaPipeLlmEngine.kt` | Gemma 1B int4 엔진 자리. 모델 파일(`/data/local/tmp/llm/gemma.task`)이 없으면 `isAvailable()=false` → 규칙 기반. MediaPipe 연결은 `TODO(A01)` |
| `di/AiModule.kt` | `AiDatabase`·`CatalogDao` 제공, `LlmEngine` ← `MediaPipeLlmEngine` 바인딩 |
| `ui/AiShoppingViewModel.kt` | `AiShoppingUiState`(메시지·후보·선택 id·예산·기간·인원·오프라인 여부·오류). 시작 시 동기화(+시드) 후 `ShoppingAgent` 생성. `send()`, `retry()`, `toggle()`, `reset()`. 추론은 `Dispatchers.Default` |
| `ui/AiShoppingScreen.kt` | 피그마 aiShopping 화면: 개인정보 안내 카드(오프라인이면 "저장된 상품으로 추천해요"), 인사·예시 요청, 말풍선, 로딩 카드, 후보 행(담기 토글), 예산 카드(합계·사용률·남은 금액), 후속 요청 칩, 입력창, 하단 "장바구니 확인" 바와 펼친 장바구니 시트. `AiShoppingContent`는 상태 없는 본문 |

---

## 9. shopper 모듈

### 9.1 data · di · navigation

| 파일 | 역할 |
|---|---|
| `data/repository/ShopperRepository.kt` | 조회(`getAvailableOrders`, `getMyOrders`, `getOrder`, `getProfile`)와 동작(`accept`, `arrive`, `pick`, `soldOut`, `saveReceiptSummary`, `pay`, `depart`, `doorDelivered`). 동작은 서버가 바꾼 주문을 돌려줌 |
| `data/fake/FakeShopperRepository.kt` | `FakeShopperData`(주문 #1024 코스트코 대구점 등 가상 데이터)와 가짜 "서버": 상태 전이·환불액을 흉내 내고, 영수증 숫자(일치 품목 수·합계·품목별 금액)는 `SHOPPING` 일 때만 받아 저장함 |
| `data/remote/RemoteShopperRepository.kt` | Retrofit 구현. 회원권·문 앞 사진은 multipart JPEG, 영수증은 사진 없이 숫자만 JSON |
| `di/ShopperRepositoryModule.kt` | Fake ↔ Remote 교체 지점 (현재 Fake) |
| `navigation/ShopperNavigation.kt` | `shopperGraph()` — ShopperPending, ShopperHome(하단 탭), ShopperOrder, ShopperReceipt(배송 출발 후 주문 화면으로) |

### 9.2 device (기기 기능)

| 파일 | 역할 |
|---|---|
| `device/DeviceActions.kt` | `dial()`(ACTION_DIAL, 통화 권한 불필요), `hasPermission()`, 현재 위치(최대 5초, 실패 시 null), 사진 JPEG 변환(EXIF 회전 보정, 긴 변 1600px, `toUploadJpeg`, `sampleSize`, `decodeThumb`), `rememberPermissionRequest()`, `rememberPhotoCapture()`(시스템 카메라 + FileProvider) |
| `device/ReceiptCamera.kt` | CameraX `ReceiptCameraState.capture()`, `ReceiptCameraPreview`. 원본은 저장하지 않음 |
| `AndroidManifest.xml` | CAMERA, 위치(FINE/COARSE) 권한, 카메라·GPS `required=false`, FileProvider(`res/xml/shopper_file_paths.xml`) |

### 9.3 ui

| 파일 | 화면 / 역할 |
|---|---|
| `ui/common/ShopperUi.kt` | 표시 변환(`formatHm`, `formatKoreanTime`, `OrderStatus.shopperLabel`, `groupByZone`, `zoneTitle`, `withObjectParticle`(을/를)), `ShopperModeBadge`, `ShopperTopBar` |
| `ui/main/ShopperMainScreen.kt` | 하단 탭 4개. 오늘 주문 / 새 배송(수락 전 주문) / 배달(ASSIGNED·SHOPPING·PAID·DELIVERING) / 마이. 정산 내역(`ui/settlement/SettlementScreen.kt`, 서버가 계산한 배달비)과 완료한 배달(`ui/completed/CompletedDeliveriesScreen.kt`)은 별도 화면, 탭마다 알림함 종 버튼, 시스템 알림 설정 열기, 도움말(고객센터 번호 미정이라 안내 토스트) |
| `ui/main/ShopperTabs.kt` | 피킹(도착 안내, 품목 진행, 다음에 찾을 상품) · 배달(배송지, 문 앞 사진 인증 안내) · 마이(프로필, 회원권 상태, 완료한 배달, 설정) 탭 내용. 목록 API 에 없는 값은 주문 상세로 채운다 |
| `ui/home/ShopperHomeScreen.kt` | `ShopperHomeViewModel`(프로필·내 주문·수락 대기 주문 로드), "오늘 주문" 탭 본문: 인사 카드, 진행 중 주문, 새 주문 요청, 완료 주문. 공용 `OrderCard`, `StatusPill`, `EmptyLine` |
| `ui/order/ShopperOrderScreen.kt` | `ShopperOrderActions`, `ShopperOrderViewModel`(`act {}`로 요청 중 버튼 막기·오류 토스트, 위치 확인 중 표시). 상태 카드, 기획서 ⑤ 품목별 장보기(구역별 묶음·진행 바·담음/품절 버튼), 담음 수량(2개 이상)·품절 확인 팝업([확인] 전 서버 전송 없음), 읽기 전용 품목·금액·배송지 카드(고객 전화), 상태별 하단 버튼 |
| `ui/receipt/ReceiptScreen.kt` | 피그마 receipt 흐름. `ReceiptStep` = Capture → Gallery(Photo Picker 여러 장, 빼기/추가) → Queue(사진 모음) → Result(대조 결과, 금액 수정 시트) / MissingPart(일부 누락, 다시 찍기) → Paid(결제 완료, 배송 출발). `ReceiptViewModel`이 사진 모음 관리, 기기 OCR 인식과 주문 대조, 금액 수정(기기에서 다시 대조)을 맡는다. 결제할 때 숫자 3가지(일치 품목 수·품목별 금액·합계)를 서버에 저장하고(실패해도 결제는 진행) 결제·출발을 요청한다. 사진은 서버로 보내지 않는다 |
| `ui/pending/ShopperPendingScreen.kt` | 쇼퍼 가입 후 관리자 승인 전 화면, 로그아웃 |

---

## 10. API 목록

모든 경로는 `TODO(명세 9장)`: 명세서 확정 전 추정값.

| 구분 | 메서드·경로 |
|---|---|
| 인증 | `POST api/auth/signup`, `GET api/auth/email-check`, `POST api/auth/login`, `POST api/auth/logout` |
| 상품 | `GET api/stores`, `GET api/products`, `GET api/products/{productId}` |
| 장바구니 | `GET api/cart`, `PUT api/cart/{productId}`, `DELETE api/cart/{productId}` |
| 주문 | `POST api/orders/quote`, `POST api/orders`, `GET api/orders`, `GET api/orders/{orderId}`, `POST api/orders/{orderId}/cancel` |
| 회원 | `GET api/members/me`, `PUT api/members/me/fcm-token`, `GET api/notifications` |
| A01 | `GET api/catalog?version=` (304 지원) |
| 쇼퍼 조회 | `GET api/shopper/orders/available`, `GET api/shopper/orders`, `GET api/shopper/orders/{orderId}`, `GET api/shopper/settlements` |
| 쇼퍼 동작 | `POST api/shopper/orders/{orderId}/` + `accept`, `arrive`, `items/{orderItemId}/pick`, `items/{orderItemId}/sold-out`, `receipt`(JSON), `pay`, `depart`, `door-delivered`(multipart photo) |

---

## 11. 테스트

실행: `./gradlew testDebugUnitTest`, 화면 PNG: `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug`

| 모듈 | 테스트 파일 | 내용 |
|---|---|---|
| core | `util/NameMaskerTest` | 이름 마스킹 |
| core | `fcm/FcmEventTest` | 푸시가 지금 로그인한 회원 앞으로 온 것인지 |
| ai | `harness/ConstraintExtractorTest`, `InputGuardTest`, `ModelOutputParserTest`, `OutputValidatorTest`, `RuleBasedRecommenderTest`, `ShoppingAgentTest`, `EvalRequestsTest`(+ `resources/eval_requests_v1.txt` 고정 요청 20개), `TestCatalog` | 하네스 순수 로직 |
| ai | `ui/AiShoppingScreenshotTest` | AI 장보기 화면 스냅샷(기본·로딩·결과·장바구니 상태·펼침·오프라인·오류·거절 등) |
| customer | `AiCartViewModelTest` | AI 후보 담기/빼기 → 장바구니 반영 |
| customer | `CartSyncTest`, `CartDaoTest`(+ 공용 `TestCart.kt`) | 회원별 장바구니와 서버 동기화(계정 전환·오프라인·동시 수정·거절), 진짜 Room DAO 와 옛 DB 업그레이드 |
| customer | `CustomerScreenshotTest` | 고객 화면 스냅샷(로그인·가입·홈·카테고리·상품 상세·장바구니·주문서·주문내역·주문 상세 단계별·알림함·마이 시트) |
| shopper | `ShopperActionsTest` | 쇼퍼 버튼 동작(수락→도착→담음/품절→영수증→결제→배송→완료 등) |
| shopper | `ShopperScreenshotTest` | 쇼퍼 화면 스냅샷(탭 4개·주문 단계별·품절 확인·영수증 15단계) |

스냅샷 PNG는 각 모듈 `src/test/snapshots/images`, 피그마 비교표는 `docs/ui-compare/README.md`.

---

## 12. 남은 TODO

코드에서 `TODO(`로 검색한다.

- `TODO(명세 9장)`: API 경로·필드명·오류 코드를 명세서 9장과 대조 (현재 추정).
- `TODO(B-서버)`: 쇼퍼 동작 API 서버 구현, 사진 업로드 한도. 서버가 열리면 `ShopperRepositoryModule`을 Remote로 교체.
- `TODO(A01)`: MediaPipe 의존성 추가·추론 연결, 프롬프트 원문 `docs/prompts/` 기록, 필요하면 임베딩 검색.
- `TODO(F22)`: 재주문, 상품평, 길찾기.
- 기타: 다크 테마, 선택 매장 DataStore 저장, 개인정보 처리방침 URL, 고객센터 번호, `FakeCatalogSeeder` 제거, 빈 파일 `ProductScreens.kt` 삭제.
