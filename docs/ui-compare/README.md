# 코드 UI ↔ 피그마 화면 비교 (2차 · 수정 후)

- 작성: 2026-12-13 · 피그마 `qPeFxeC0zpyrEPQokUEX5q` 에서 내보낸 PNG(`docs/figma/`) ↔ Compose 스냅샷(`code/`)
- 스냅샷은 Paparazzi(Pixel 5)로 찍었다: `./gradlew :customer:recordPaparazziDebug :shopper:recordPaparazziDebug :ai:recordPaparazziDebug`
- 수정 전 스냅샷은 `code-before/` 에 그대로 두었다(1차 비교 기준).
- (2026-12-13 갱신) 역할 변경으로 버튼 동작·API 연결·기기 기능도 A 가 넣었다. 서버가 아직 없는 자리는 `TODO(B-서버)`. 아래 표의 "남은 차이"에 있던 `TODO(B)` 는 대부분 해결됐다.

## 요약

- 피그마 화면 기준 짝: 고객 10 · 쇼퍼 21(영수증 15 포함). 피그마에만 있던 화면(AI 오류·저장된 상품·장바구니 펼침, 품절 확인 시트, 피킹 완료, NFC 불일치, 영수증 흐름 전체)을 모두 코드로 만들었다.
- 스냅샷: 고객 42 + AI 10 + 쇼퍼 40 = 92장. (추가: 마이 이용 매장·개인정보 시트, 쇼퍼 정산 내역 시트, NFC 꺼짐·확인 중·디버그 가짜 태그, 주문 처리 중 버튼, 로그인 고객/쇼퍼 탭·자동 로그인·아이디/비밀번호 찾기·쇼퍼 지원, 서버 DB 상위 탭 9개·하위 카테고리 글자 탭 category_snack, category_snack_nut)
- 디자인 시스템 변경(`core/designsystem`)
  - 이모지 → Material Symbols 선 아이콘: `BcIcons`(새로 추가), `ProductArt(icon, background)`, `ProductVisual.art(name, category)`. `ProductVisual.emoji / categoryEmoji / background(id)` 는 삭제.
  - 색: `BcColor.Scrim`(시트 뒤 어둡게, #172354 30%) 추가. 나머지 23색·글자 크기는 피그마와 원래 같았다.
  - 컴포넌트: `ProductThumb(art)`, `ProductCardGrid`(+ 버튼 없음), `ProductCardList(added)`, `AddCartButton`, `ItemRow`(테두리 카드, 취소선 없음, `actions` 영역), `OrderStepper`(흰 카드 + 번호 원 + "n / 6"), `NoticeCard`·`NoticeTone`, `ContentState(icon)`·`ContentStateCard`, `SkeletonCard`, `BcBottomSheet`, `SheetResultHeader`, `FloatingCartBar`(제목·개수·아이콘 지정), `StoreTopAppBar`(매장명 가운데), `DetailTopAppBar`(← + 왼쪽 정렬 제목 + 오른쪽 동작), `NotificationAction`, `ShopperTab`·`ShopperBottomNavigation`.
  - 하단 탭 AI 아이콘: 보라 반짝이 → 별(피그마). 6단계 라벨: 접수·쇼퍼 배정·장보는 중·결제 완료·배송 중·수령 완료.
- 남은 차이(이유)
  1. 피그마 화면의 상태 표시줄·시스템 푸시 알림(`orderDetailScreen` 상단 품절 푸시)은 시스템 UI라 스냅샷에 없다.
  2. 이름 가리기: 피그마 "민** 님", 코드 "한○○ 님"(`NameMasker` 규칙). util 은 바꾸지 않았다 — 팀 결정 필요.
  3. 픽업존 이름: 피그마 "수성 픽업존 / A-03 보관함 · 1층", 가짜 데이터는 "BigCart 픽업존 A-03 / 주소". 서버 `lockerName`·`lockerAddress` 를 그대로 표시하므로 실제 값이 오면 맞춰진다.
  4. AI 화면 오른쪽 위: 피그마는 알림 버튼, 코드는 "새 대화" 버튼(이 화면에서 대화를 비울 다른 자리가 없어서 유지).
  5. 주문 상세 "오늘 오후 6시 예정": 예상 시각 필드가 API 에 없어 비움 `TODO(명세 9장)`.
  6. 피그마 이미지 영역은 실제 사진 자리다. 기기에서는 CameraX 미리보기·Photo Picker 로 고른 실제 사진 썸네일이 들어간다(스냅샷은 권한·사진이 없어 그림으로 그린다).
  7. AI 후속 요청 칩·스크롤: 스냅샷은 스크롤 전 모습이라 맨 아래 칩이 잘려 보인다(실기기는 자동 스크롤).

## 고객

| 피그마 | 수정 후 코드 | 남은 차이 |
|---|---|---|
| <img src="../figma/customer/homeScreen.png" width="220"><br>`homeScreen` | <img src="code/customer/home.png" width="220"><br>`home` | 없음(배너·카테고리·섹션·카드·탭 일치). 하단 장바구니 바는 담은 상품이 있을 때만 뜬다(`home_withCart` 스냅샷은 장바구니 요약 Flow 가 찍기 전에 채워지지 않아 바가 안 보임 — 실기기에서는 보임) |
| <img src="../figma/customer/aiShoppingScreen.png" width="220"><br>`aiShoppingScreen` | <img src="code/customer/ai_result.png" width="220"><br>`ai_result` | 오른쪽 위 버튼(남은 차이 4). 추천 상품·가격은 규칙 기반 가짜 카탈로그 값 |
| <img src="../figma/customer/aiCartState08.png" width="220"><br>`aiCartState01~15`·`aiCachedCartState01~15` | <img src="code/customer/ai_cartState.png" width="220"><br>`ai_cartState` | 없음. 처음엔 아무것도 담지 않고 상품마다 담기 버튼 → 초록 체크, 하단 바 개수·금액 변경 |
| <img src="../figma/customer/aiShoppingCartExpandedExample.png" width="220"><br>`aiCartOverlay00~15` | <img src="code/customer/ai_cartExpanded.png" width="220"><br>`ai_cartExpanded` | 없음. 바의 ^ 로 펼침/접기, 바를 누르면 담은 상품을 장바구니로 보냄 |
| <img src="../figma/customer/aiShoppingLoadingScreen.png" width="220"> | <img src="code/customer/ai_loadingFigma.png" width="220"><br>`ai_loadingFigma` | 없음 |
| <img src="../figma/customer/aiShoppingErrorScreen.png" width="220"> | <img src="code/customer/ai_error.png" width="220"><br>`ai_error` | 없음. 추천 중 예외가 나면 오류 카드 + 다시 시도(같은 요청 재실행) |
| <img src="../figma/customer/aiShoppingCatalogFallbackScreen.png" width="220"> | <img src="code/customer/ai_catalogFallback.png" width="220"><br>`ai_catalogFallback` | 없음. 카탈로그 동기화 실패(비행기 모드) 시 "저장된 상품으로 추천해요" |
| <img src="../figma/customer/orderReceivedScreen.png" width="220"> | <img src="code/customer/orderDetail_placed.png" width="220"><br>`orderDetail_placed` | 예상 시각(남은 차이 5) |
| <img src="../figma/customer/orderDetailScreen.png" width="220"> | <img src="code/customer/orderDetail_shopping.png" width="220"><br>`orderDetail_shopping` | 상단 품절 푸시는 시스템 알림(남은 차이 1) |
| <img src="../figma/customer/orderAllOutOfStockScreen.png" width="220"> | <img src="code/customer/orderDetail_allSoldOut.png" width="220"><br>`orderDetail_allSoldOut` | 없음 |

### 코드에만 있는 고객 화면(디자인 시스템 토큰·아이콘만 맞춤)

| | | | |
|---|---|---|---|
| <img src="code/customer/category.png" width="180"><br>`category` | <img src="code/customer/productDetail.png" width="180"><br>`productDetail` | <img src="code/customer/cart.png" width="180"><br>`cart` | <img src="code/customer/checkout.png" width="180"><br>`checkout` |
| <img src="code/customer/orderList.png" width="180"><br>`orderList` | <img src="code/customer/notifications.png" width="180"><br>`notifications` | <img src="code/customer/myPage.png" width="180"><br>`myPage` | <img src="code/customer/orderDetail_delivering.png" width="180"><br>`orderDetail_delivering` |
| <img src="code/customer/home_loading.png" width="180"><br>`home_loading` | <img src="code/customer/home_error.png" width="180"><br>`home_error` | <img src="code/customer/cart_empty.png" width="180"><br>`cart_empty` | <img src="code/customer/login.png" width="180"><br>`login` |

## 쇼퍼

| 피그마 | 수정 후 코드 | 남은 차이 |
|---|---|---|
| <img src="../figma/shopper/pickingScreen.png" width="220"> | <img src="code/shopper/order_shopping.png" width="220"><br>`order_shopping` | 없음 |
| <img src="../figma/shopper/pickingReadyScreen.png" width="220"> | <img src="code/shopper/picking_ready.png" width="220"><br>`picking_ready` | 없음 |
| <img src="../figma/shopper/pickingOutOfStockConfirmScreen.png" width="220"> | <img src="code/shopper/picking_soldOutConfirm.png" width="220"><br>`picking_soldOutConfirm` | 없음. 품절 버튼 → 확인 시트 → 서버 품절 API |
| <img src="../figma/shopper/nfcWaitingScreen.png" width="220"> | <img src="code/shopper/pickupNfc_waiting.png" width="220"><br>`pickupNfc_waiting` | 보관함 이름·고객 이름 표기(남은 차이 2·3) |
| <img src="../figma/shopper/nfcSuccessScreen.png" width="220"> | <img src="code/shopper/pickupNfc_done.png" width="220"><br>`pickupNfc_done` | 이름 표기(남은 차이 2) |
| <img src="../figma/shopper/nfcMismatchScreen.png" width="220"> | <img src="code/shopper/pickupNfc_mismatch.png" width="220"><br>`pickupNfc_mismatch` | 보관함 이름(남은 차이 3) |
| <img src="../figma/shopper/receiptCaptureScreen.png" width="220"> | <img src="code/shopper/receipt_capture.png" width="220"><br>`receipt_capture` | 카메라 미리보기 자리(남은 차이 6) |
| <img src="../figma/shopper/receiptCaptureNextScreen.png" width="220"><br>(`receiptCaptureThirdScreen` 같은 형태) | <img src="code/shopper/receipt_captureNext.png" width="220"><br>`receipt_captureNext` | 위와 같음 |
| <img src="../figma/shopper/receiptGalleryMultiSelectScreen.png" width="220"> | <img src="code/shopper/receipt_galleryMulti.png" width="220"><br>`receipt_galleryMulti` | 실제 사진 썸네일(남은 차이 6) |
| <img src="../figma/shopper/receiptGalleryAppend1Screen.png" width="220"><br>(`receiptGalleryAppend2Screen` 같은 형태) | <img src="code/shopper/receipt_galleryAppend.png" width="220"><br>`receipt_galleryAppend` | 위와 같음 |
| <img src="../figma/shopper/receiptPhotoQueueOneScreen.png" width="220"> | <img src="code/shopper/receipt_queue1.png" width="220"><br>`receipt_queue1` | 위와 같음 |
| <img src="../figma/shopper/receiptPhotoQueueTwoScreen.png" width="220"> | <img src="code/shopper/receipt_queue2.png" width="220"><br>`receipt_queue2` | 위와 같음 |
| <img src="../figma/shopper/receiptPhotoQueueThreeScreen.png" width="220"> | <img src="code/shopper/receipt_queue3.png" width="220"><br>`receipt_queue3` | 위와 같음 |
| <img src="../figma/shopper/receiptResultScreen.png" width="220"> | <img src="code/shopper/receipt_result.png" width="220"><br>`receipt_result` | 없음(대조 값은 B 의 OCR 결과를 표시할 자리, 지금은 가짜 값) |
| <img src="../figma/shopper/receiptMismatchScreen.png" width="220"> | <img src="code/shopper/receipt_mismatch.png" width="220"><br>`receipt_mismatch` | 없음 |
| <img src="../figma/shopper/receiptAmountEditScreen.png" width="220"> | <img src="code/shopper/receipt_amountEdit.png" width="220"><br>`receipt_amountEdit` | 숫자 입력 칸(BcTextField) → 서버 금액 수정 API 로 다시 대조 |
| <img src="../figma/shopper/receiptMissingPartScreen.png" width="220"> | <img src="code/shopper/receipt_missingPart.png" width="220"><br>`receipt_missingPart` | 없음 |
| <img src="../figma/shopper/receiptPaidScreen.png" width="220"> | <img src="code/shopper/receipt_paid.png" width="220"><br>`receipt_paid` | 고객 이름 표기(남은 차이 2) |

### 쇼퍼 하단 탭(2026-12-13 결정: 탭 구조로 변경)

피그마 `BottomNavigation` Role=Shopper(오늘 주문 · 피킹 · 배달 · 마이)를 `ShopperMainScreen` 에 붙였다. 탭 화면 자체는 피그마에 없어 디자인 시스템 컴포넌트로 구성했다. 주문 상세·영수증·NFC 는 탭 위에 쌓이는 화면이라 피그마처럼 탭 바가 보이지 않는다.

| 피그마 탭 바 | 오늘 주문 | 피킹 | 배달 | 마이 |
|---|---|---|---|---|
| <img src="../figma/design set/BottomNavigation.png" width="220"> | <img src="code/shopper/home.png" width="160"><br>`home` | <img src="code/shopper/tab_picking.png" width="160"><br>`tab_picking` | <img src="code/shopper/tab_delivery.png" width="160"><br>`tab_delivery` | <img src="code/shopper/tab_my.png" width="160"><br>`tab_my` |
| 빈 목록 | <img src="code/shopper/home_empty.png" width="160"><br>`home_empty` | <img src="code/shopper/tab_picking_empty.png" width="160"><br>`tab_picking_empty` | <img src="code/shopper/tab_delivery_empty.png" width="160"><br>`tab_delivery_empty` | |

- 오늘 주문: 기존 쇼퍼 홈 목록(진행 중 · 새 주문 요청 · 완료). 로그아웃 아이콘은 마이 탭으로 옮김.
- 피킹: 내 주문 중 `SHOPPING`. 배달: `PAID`·`DELIVERING`(서버 status 로 나눠 보여 주기만 함).
- 마이: 프로필 카드(/api/members/me) · 정산 내역(완료 주문 시트, 정산 금액은 `TODO(B-서버)`) · 알림 설정(시스템 앱 알림 설정) · 고객센터(번호 확정 전 안내 토스트) · 로그아웃.
- 남은 차이: 탭 화면(목록·마이)은 피그마 프레임이 없어 비교 대상이 없다.

### 코드에만 있는 쇼퍼 화면(디자인 시스템만 맞춤)

| | | | |
|---|---|---|---|
| <img src="code/shopper/order_placed.png" width="180"><br>`order_placed` | <img src="code/shopper/order_assigned.png" width="180"><br>`order_assigned` | <img src="code/shopper/order_paid.png" width="180"><br>`order_paid` | <img src="code/shopper/home_error.png" width="180"><br>`home_error` |
| <img src="code/shopper/order_delivering_pickup.png" width="180"><br>`order_delivering_pickup` | <img src="code/shopper/order_delivering_door.png" width="180"><br>`order_delivering_door` | <img src="code/shopper/order_completed.png" width="180"><br>`order_completed` | <img src="code/shopper/pending.png" width="180"><br>`pending` |

## 디자인 시스템(피그마 Design System 페이지)

| 피그마 | 코드 |
|---|---|
| <img src="../figma/design set/ItemRow.png" width="300"> | `ItemRow` — 테두리 카드, 품절은 연빨강 썸네일 + 배지 |
| <img src="../figma/design set/OrderStepper.png" width="300"> | `OrderStepper` — 흰 카드, 번호 원 6개, "n / 6" |
| <img src="../figma/design set/FloatingCartBar.png" width="300"> | `FloatingCartBar` — 남색 바, 카트 아이콘·제목·개수·금액·오른쪽 아이콘 |
| <img src="../figma/design set/ProductCard.png" width="300"> | `ProductCardGrid` / `ProductCardList` + `AddCartButton` |
| <img src="../figma/design set/ContentState.png" width="300"> | `ContentState` / `ContentStateCard` / `SkeletonCard` |
| <img src="../figma/design set/BottomSheet.png" width="300"> | `BcBottomSheet` + `SheetResultHeader` |
| <img src="../figma/design set/BottomNavigation.png" width="300"> | `CustomerBottomNavigation` / `ShopperBottomNavigation`(`ShopperMainScreen` 에 붙임) |
| <img src="../figma/design set/TopAppBar.png" width="300"> | `StoreTopAppBar` / `DetailTopAppBar` / `ShopperTopBar`(쇼퍼 모드 배지: 연분홍 + 남색 글자) |

## 로그인 · 아이디/비밀번호 찾기 (2026-12-14)

| | | | |
|---|---|---|---|
| <img src="code/customer/login.png" width="180"><br>`login` | <img src="code/customer/login_autoOff.png" width="180"><br>`login_autoOff` | <img src="code/customer/login_shopper.png" width="180"><br>`login_shopper` | <img src="code/customer/login_roleMismatch.png" width="180"><br>`login_roleMismatch` |
| <img src="code/customer/findId.png" width="180"><br>`findId` | <img src="code/customer/findId_result.png" width="180"><br>`findId_result` | <img src="code/customer/findId_notFound.png" width="180"><br>`findId_notFound` | <img src="code/customer/shopperApply.png" width="180"><br>`shopperApply` |
| <img src="code/customer/findPw_request.png" width="180"><br>`findPw_request` | <img src="code/customer/findPw_code.png" width="180"><br>`findPw_code` | <img src="code/customer/findPw_codeExpired.png" width="180"><br>`findPw_codeExpired` | <img src="code/customer/findPw_reset.png" width="180"><br>`findPw_reset` |
| <img src="code/customer/findPw_done.png" width="180"><br>`findPw_done` | | | |
