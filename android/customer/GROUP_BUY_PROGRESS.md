# Figma 2026-12-21(15:00 이후) 화면 구현 진행표

기준: `docs/figma/화면별_상호작용.md` + `docs/figma/BigCart_2026-12-21_After_1500_PNG/` 의 폴더 01~13.
브랜치: `feature/figma-1221-screens` (master 6a35786 에서 분기). 커밋·push 안 함.

## 진행 규칙 (사용자 지시 요약)
- 번호 순서대로, 테스트·에뮬레이터·실제 API 없이 가짜 데이터만.
- 이미 만든 화면은 UI 를 다시 만들지 않는다. 단 `화면별_상호작용.md` 에 바뀐 동작이 있으면 반드시 고친다.
- 같은 화면의 다른 상태 PNG 는 새 Screen 이 아니라 기존 Screen 의 상태로 넣는다.
- 컴파일 확인은 4·8·11번 뒤에만.

## 번호별 상태

| 번호 | 폴더 | 상태 | 수정한 파일 | 남은 문제 |
|---|---|---|---|---|
| 1 | 01_쇼퍼_회원가입 | 완료(기존 화면, 문구만 수정) | shopper `ui/pending/ShopperPendingScreen.kt` | 가입·카드 촬영·OCR·재인증·승인 대기 화면은 이미 있어 UI 는 넘어감. 문서와 다른 점만 고침: 승인 대기 [확인]→로그인, 미인증 "멤버십 인증하기", 반려 "멤버십 다시 인증하기". 피그마의 "1초 후 자동 전환"은 실제 OCR·서버 응답 시간으로 대신함. 승인 대기 PNG 의 하단 쇼퍼 탭(잠김)은 기존 화면에 없음 → 확인 필요 |
| 2 | 02_하단_내비게이션 | 완료 | core `designsystem/Components.kt`(CustomerTab.Orders → GroupBuy "소분 구매"), customer `ui/main/CustomerMainScreen.kt`, `navigation/CustomerNavigation.kt`, `navigation/GroupBuyRoutes.kt`(신규), `ui/groupbuy/GroupBuyTab.kt`(신규, 11번에서 채움), test `CustomerScreenshotTest.kt`(Orders → My 참조만) | 고객 탭: 홈/카테고리/AI 장보기/소분 구매/마이. 주문내역은 마이 → `Route.OrderList`. 주문 상세 "주문내역 보기"도 `Route.OrderList`. 쇼퍼 탭(오늘 주문/피킹/배달/마이)은 이미 같아서 그대로. 소분 구매 아이콘은 `BcIcons.box`(Inventory2) 로 대신함 → 확인 필요 |
| 3 | 03_일반_주문서 | 완료 | `ui/order/CheckoutScreen.kt`(다시 씀), `ui/order/CheckoutSchedule.kt`(신규: 달력·2시간 시간대), `data/SavedAddress.kt`(배송지 목록은 서버 `/api/addresses`), `navigation/CustomerNavigation.kt` | 기존 주문서가 문서와 달라서 고침: 배송 날짜(달력, 2026-12-22 변경: 오늘부터 2주 후까지 요일 제한 없이, 한 달 전체 표시에 고를 수 있는 날만 파란 칸, 달 넘기기) → 배송 시간 14·16·18시(준비 2시간 안은 "마감") → 배송지 카드(기본 배송지·받는 사람·[배송지 변경]) → 결제 예정 금액. 날짜·시간 전엔 하단이 회색 안내. 배송지 변경 → 목록 [이 배송지로 주문] / [새 배송지 입력] → 새 배송지(우편번호 검색) [이 주소로 주문]. 배송지를 바꾸면 날짜·시간을 다시 고름(문서 CheckoutAlternateAddress). 결제 뒤 "주문 접수" 화면 → [주문 상세 보기]. 이전 30분 시간 시트(DeliveryTime.kt)와 VM 함수는 테스트가 써서 지우지 않음. 주문 상품 목록은 시안에 없지만 금액 카드 아래에 남김 |
| 4 | 04_마이페이지 | 완료 | `ui/mypage/MyPageScreen.kt`, `ui/main/CustomerMainScreen.kt` | 마이 화면은 있어서 문서와 다른 부분만 더함: "내 쇼핑" 카드(주문내역 → 주문내역 화면, 찜 내역 → 5번), "최근 주문" 카드(내 주문 중 가장 최근 1건 → 주문 상세). 시안의 "내 스탬프 N개"는 데이터가 없어 넣지 않음 → 확인 필요. 최근 주문의 "OO 외 2종"은 목록 응답에 상품명이 없어 "상품 N개"로 대신함. 컴파일 확인: `:app:compileDebugKotlin` BUILD SUCCESSFUL (12-21) |
| 5 | 05_찜_내역 | 완료(신규) | `data/Wishlist.kt`(신규), `ui/wishlist/WishlistScreen.kt`(신규), `navigation/MyRoutes.kt`(신규), `ui/product/ProductDetailScreen.kt`(하트 ↔ 찜), `navigation/CustomerNavigation.kt`, `ui/main/CustomerMainScreen.kt` | 마이 → 찜 내역. "N개 상품" 목록(상품 → 상세, 하트 → 해제), 해제 뒤 [실행 취소](직전 1개를 원래 자리로), 비면 "아직 찜한 상품이 없어요" + [상품 둘러보기](→ 카테고리 탭). 상품 상세 하트가 찜 내역과 이어짐(WishlistDetail* 상태). 찜 API 가 없어 앱 메모리에만 둠(앱 재시작 시 비어 있음) → TODO(B-서버). 시안은 하트가 파란색인데 상품 상세의 기존 하트는 분홍(Accent) 그대로 둠 → 확인 필요 |
| 6 | 06_카테고리 | 완료(기존 화면 + 검색) | `ui/category/CategoryScreen.kt` | 카테고리 화면은 있어서 UI 는 넘어감. 문서와 다른 점만 더함: 제목 "상품 둘러보기", 위 검색 칸("상품 이름을 검색해 보세요")으로 지금 카테고리 상품을 이름으로 거르기, 목록 머리 "N개 상품" / "'베이글' 검색 결과", 결과 없음 상태. 시안의 상위 탭 4개(전체·신선·베이커리·생활)+원형 버블은 서버 카테고리(23개) 구조와 달라 기존 칩·하위 탭을 그대로 둠 → 확인 필요. 상품 → 상세는 기존대로 |
| 7 | 07_홈_검색 | 완료 | `ui/home/ProductSearchScreen.kt`(새), `ui/home/HomeScreen.kt`, `ui/main/CustomerMainScreen.kt`, `ui/category/CategoryScreen.kt` | HomeSearchHome: 홈 검색 칸을 누르면 홈 탭 안에서 "상품 검색"(Focus: 최근 검색·안내 문구 / Typed: [검색어 지우기]·[검색]) 이 열림. [검색] → 카테고리 탭(상품 둘러보기)에 그 검색어로 결과(HomeSearchResult) → 상품 → 상세(HomeSearchResultDetail), 뒤로 가면 결과. 최근 검색어는 메모리(`RecentSearches`, 최대 10개) → 앱 재시작 후 유지 여부 확인 필요. 시안의 한글 자판 그림은 기기 자판으로 대신함. 결과 화면에서 뒤로 가기는 홈(문서대로) |
| 8 | 08_영수증_OCR | 완료(기존 화면 + 문서 변경분) | `shopper/.../ui/receipt/ReceiptScreen.kt` | 촬영·갤러리·인식 중·일부 누락은 이미 있어 넘어감. 문서대로 바꾼 것: 제목 "영수증 인식 결과", 머리 카드("3 / 3 품목 일치" / 중복이면 "확인이 필요한 품목이 있어요"), 합계 카드(영수증 합계·주문 대조 금액), "품목 확인 N개", 품목마다 수량·[수정]·[삭제], 삭제 확인 → "상품을 삭제했어요"+[삭제 취소], [＋ 상품 추가](상품명·수량·개당 가격·상품 금액, [상품 저장]), [영수증 사진 추가] → 카메라 열기/사진 선택, 가격 다른 품목 수정에 주문 금액 적용 버튼, 결제 완료 화면 문구("결제 완료로 바꿨어요", 결제 금액·영수증 품목) + [배달 준비 보기] → 주문 화면(배송 출발). 수정·삭제·추가·사진 추가는 전체 화면 대신 하단 시트로 띄움. 중복 판정은 아직 ReceiptMatcher 가 만들지 않음(TODO, 미리보기 데이터만). **컴파일 확인: `:app:compileDebugKotlin` 통과** |
| 9 | 09_배달_완료 | 완료(기존 화면 + 주문내역 카드) | `ui/order/OrderScreens.kt` | 배달 완료·주문 상세·쇼퍼 배달 화면은 이미 있어 넘어감. 마이 → 주문내역 연결은 4번에서 함. 주문내역을 시안대로 바꿈: "진행 중인 주문 / 지난 주문 N건" 머리, 카드("주문 #1024" + 상태 배지(완료는 "배달 완료"), 매장, "문 앞 배송 · 주문일", 상품 금액), [재주문] → [다시 담기]. 카드 → 주문 상세(orderReceived). 목록 응답에 배달 시간대·품목 이름이 없어 주문일·"상품 N개" 로 보여 줌(TODO B-서버). 주문내역은 하단 탭 없는 화면(시안은 하단 탭 보임) → 확인 필요 |
| 10 | 10_소분_구매_이전_버전 | 보류(만들지 않음) | 없음 | 문서 첫머리에 "10 은 같은 날 만든 개편 전 기록, 현재 소분 구매는 11" 이라고 적혀 있어 화면을 만들지 않음. 11번에 없는 이전 기능(만남 장소·마감일 D0~D5, 아침 세트 상세, 만료 방·만료 알림)은 들이지 않음 → 이 기능들이 필요하면 알려 주세요 |
| 11 | 11_소분_구매와_장바구니 | 완료(신규) | `ui/groupbuy/GroupBuyTab.kt`(다시 씀), `ui/groupbuy/SmallOrderScreens.kt`(새), `ui/cart/CartScreen.kt`, `navigation/CustomerNavigation.kt` | 소분 구매 탭 안: 01 방 목록(진행 바, ＋ 버튼) → 02 매장 선택 → 방 만들기(방 제목·구매 매장·[매장 변경]·나눌 상품·[＋ 상품 추가]·인원·배달비, 상품 없으면 [방 만들기] 꺼짐) → 상품 추가(검색, 상품 버튼, "N종 담기") → 방 만들기 완료 → [방 목록 보기]. 방 카드 → 03 방 상세(소분 단가·모인 수량·배달비) → [수량 고르기] → 04 수량 선택(−/＋, 남은 수량에서 ＋ 꺼짐, 금액 카드) → [소액 구매에 담기] → 장바구니 소액 구매 탭(06). 장바구니 위에 일반 구매/소액 구매 탭(07·05), 소액 [수량 변경] → 소분 구매 탭 수량 선택, 빈 상태 [소분 구매 둘러보기] → 소분 구매 탭, [N원 주문하기] → 소액 구매 주문서(08, [N원 결제하기]) → 주문 접수(12번 SmallOrderDone) → [소분 구매 돌아가기]. 금액은 모두 가짜 저장소 값. (12-22 변경: 인원 고르기 없앰, 매장·상품은 상품 API, 소액 주문서의 배송 시간 고르기 없앰, 아래 "2026-12-22 변경" 참고.) **컴파일 확인: `:app:compileDebugKotlin` 통과** |
| 12 | 12_Customer_실제_연결 | 완료(연결 확인 + 빠진 화면 1개) | `data/Reorder.kt`(ReorderReview 추가), `ui/order/ReorderReviewScreen.kt`(새), `ui/order/OrderScreens.kt`, `navigation/MyRoutes.kt`, `navigation/CustomerNavigation.kt` | 대부분 3·4·5·6·7·9·11번과 같은 프레임이라 연결만 대조함: 홈 검색 → 결과 → 상세, 홈 장바구니 바 → 장바구니, 장바구니 일반/소액 탭, 주문서(날짜·시간·배송지) → 주문 접수 → 주문 상세, 마이 → 주문내역·찜 내역, 소분 구매 전체, 배달 완료 → 상품평, AI 장보기 담기(기존). 빠져 있던 것: 주문내역 [다시 담기] → "장바구니에 다시 담기" 확인 화면(지금 가격·지난 주문 가격·품절 표시, 추가할 상품 금액은 서버 견적 값) → [장바구니에 N개 담기] → 장바구니. 주문 상세의 [재주문] 은 예전처럼 바로 담음. 카테고리 상위 탭(전체·신선·베이커리·생활)·원형 버블은 6번처럼 기존 칩 유지(확인 필요) |
| 13 | 13_Shopper_실제_연결 | 완료(연결 확인 + 1곳 고침) | `shopper/.../navigation/ShopperNavigation.kt`, `ui/main/ShopperMainScreen.kt`, `ui/receipt/ReceiptScreen.kt` | 대부분 8번 영수증 프레임이라 연결만 대조함: 피킹 완료 [영수증 사진 추가] → 촬영, 촬영·갤러리·이어서 촬영 → 인식 중 → 결과(일치·일부 누락·중복), 결과의 수정·삭제·삭제 취소·상품 추가·사진 추가(카메라 열기·사진 선택) → 결제 완료 처리. 고친 것: 결제 완료 [배달 준비 보기] 가 주문 화면으로만 돌아가던 것을 시안(ReceiptPaid → ShopperDelivery)대로 쇼퍼 홈 배달 탭으로 열게 함. **컴파일 확인: `:app:compileDebugKotlin` 통과** |

## 준비 단계 기록

### 빠지거나 겹치는 번호
- 폴더 번호 01~13 빠짐 없음.
- 10번은 문서에 "개편 전 기록", 현재 소분 구매는 11번 → 10번은 11번과 겹침.
- 12번(Customer 실제 연결)은 03·04·05·06·07·09·11 폴더 PNG 와 같은 파일명이 대부분(앱 흐름에 연결된 프레임). 새 PNG: ai*CartState, ai*CachedCartState, aiShopping*, homeScreen, product*, order*, customer*, 장바구니_일반구매_*, 마이_주문내역과_찜내역, Customer_delivery* 등.
- 13번(Shopper 실제 연결)은 08 폴더 Receipt* 와 같은 파일명 + Shopper*, picking*, receipt*Screen.
- 폴더 안 PNG 번호: 03번 폴더 `01_~05_` 연속, 11번 폴더 `01_~10_` 연속. 09번 폴더에 `CustomerMyNavigation.png`·`CustomerOrdersNavigation.png`·`MyPage.png` 가 02·04 폴더와 겹침.

### 같은 화면의 다른 상태(새 Screen 아님)
- 01: Membership* / Reverify* / Unreadable* = 회원권 촬영 화면 상태, ShopperApproval* = 승인 대기 화면 상태, ShopperLogin* = 로그인 결과.
- 02: Customer*Navigation / Shopper*Navigation = 하단 탭 선택 상태.
- 03: 01~05_주문서_*, Checkout26*, CheckoutAlternate*, CheckoutDate26 = 주문서 화면의 날짜·시간·주소 상태.
- 05: Wishlist* = 찜 내역 화면의 목록·빈 상태, WishlistDetail* = 상품 상세의 찜 상태.
- 06: Category{대분류}{소분류}{상품}Detail = 카테고리 화면 탭 상태 + 상품 상세.
- 07: HomeSearch* = 홈 검색 상태(포커스·입력·결과).
- 08: Receipt{결과}{Edit|Delete|Removed}{품목} = 영수증 결과 화면 상태.
- 11: Request{상품}{n} = 수량 선택 화면 수량 n, SmallCart{상품}{n} = 장바구니 소액 탭, RegularFrom* = 장바구니 일반 탭, SmallCheckout{상품}{n}{Time*} = 소액 주문서 시간 선택 상태, Create{매장}{n} = 방 만들기 상품 n개, Pick* = 상품 고르기 시트, Published* = 개설 완료.

### 공통으로 먼저 만든 것
- `data/groupbuy/GroupBuy.kt`: 소분 구매 모델(매장·상품·방·견적·소액 장바구니·소액 주문서)과 `GroupBuyRepository` 인터페이스.
- `data/fake/FakeGroupBuyRepository.kt`: 가짜 데이터(방 2개. 매장·나눌 상품은 12-22 부터 상품 API), `RepositoryModule` 에 `@Binds`.
- `navigation/GroupBuyRoutes.kt`(SmallCart·SmallCheckout·SmallOrderDone, REQUESTED_SPLIT_ROOM), `navigation/MyRoutes.kt`(Wishlist·ReorderReview).
- 하단 탭에 "소분 구매" 추가(고객 5탭), `ui/groupbuy/GroupBuyUi.kt` 공통 카드·스테퍼(SplitPriceCard·SplitQuantityStepper·SplitQuoteCard·SplitDeliveryCard).

## 2026-12-22 변경 (방 만들기)
- 모집 인원 설정을 없앰(`memberLimit` 삭제). 방 목록은 "N명 참여 중". 참여는 묶음 수량이 다 모일 때까지.
- 매장: 트레이더스 삭제 → `GET /api/stores` 의 코스트코 대구점·대구혁신도시점.
- 나눌 상품: `GET /api/products` 전체에서 이름이 "숫자 x 숫자" 형식인 것만(`data/groupbuy/BundleSpec.kt`). 12-22 서버 상품 391개 중 250개.
  나누는 개수는 마지막 x 뒤 숫자(500ml x 40 x 2팩 → 2개). 처음에는 모두 곱해 80개로 셌음. 소분 단가·모인 수량·모집 완료도 이 개수 기준.
  규격이 섞인 상품(2L x 24 + 500ml x 40)과 1개짜리(1.2kg x 1pack)는 개당 가격을 정할 수 없어 뺌 → 확인 필요.
- 여러 상품을 한 번에 담는 "N종 담기" 버튼은 없앰(목록이 수백 개라 한 번에 다 담김). 하나씩 추가.
- TODO(B-서버): 소분 단가 100원 단위 올림은 낱개가 아주 많으면 묶음가보다 훨씬 커짐(종이컵 1000개 17,990원 → 개당 100원, 합계 100,000원).

## 2026-12-22 변경 (docs/figma/update 시안 반영)
- [＋] → 매장 선택 없이 바로 방 만들기(기본 매장은 홈에서 고른 매장). 매장 선택은 [매장 변경] 에서만.
- 방 목록·상세: 다 모이면 초록 "모집 완료", 버튼은 "모집 완료 · 담을 수 없어요". 참여 인원 표시는 시안에 없어 삭제(`memberCount`).
- 결제 뒤 "주문 접수"(SmallOrderDone) 대신 소분 구매 탭의 "참여 완료" → [내가 참여한 방 보기]. 시안에는 라면 1개만 참여 완료, 나머지 수량은 주문 접수로 적혀 있지만 모두 참여 완료로 통일함(12-22 확정).
- 소액 구매 주문서의 배송 시간 고르기를 없앰(시안 09·10, 12-22 확정). 소분 주문은 방의 배송일만 있고 시간대를 정하지 않음. 쇼퍼 앱 소분 배달의 배송 시간 표시도 없앰.
- 방 관리: 내 방 상세(방장/참여 중), 내 수량 수정(확인 창), 방장 방 삭제(확인 창). `SplitRoom.isHost`·`myQuantity`, 저장소 `changeMyQuantity`·`deleteRoom`.
- 시안과 다르게 둔 것(사용자가 정한 내용 우선): 대행 수수료 줄, 매장 2곳, "숫자 x 숫자" 상품만, 여러 종 한 번에 담기 버튼 없음, 샘플 두 번째 방은 베이글 12입 대신 그릭요거트 400g x 6.
- 장바구니·주문서의 하단 탭은 시안에 보이지만 앱 구조(탭 밖 화면)대로 두지 않음. 일반 구매 화면(09, 12~16)은 이번에 고치지 않음.
- 상품 추가: 카테고리 탭과 같은 상품 카드(사진·이름·가격·소분 단가·누적 주문)로 바꿈. 검색 칸 오른쪽 돋보기나 키보드의 검색을 눌러야 검색함. 카드를 누르면 상세가 아니라 방에 담김.
- TODO(B-서버): 방 삭제 시 참여자 환불·알림, 결제한 뒤 수량을 바꿀 때 추가 결제·환불.

## 2026-12-22 변경 (서버 연결)
위 기록 중 가짜 데이터, "숫자 x 숫자" 상품 고르기(`BundleSpec.kt`), 여러 상품 담기는 더 이상 맞지 않음.
- `RepositoryModule` 이 `RemoteGroupBuyRepository` 를 씀. 가짜 저장소는 미리보기와 테스트용으로 남김.
- 나눌 상품은 `GET /api/split-rooms/products`(36개), 방 하나에 상품 5개까지(모든 상품이 다 차야 모집 완료).
- [참여 취소] 추가. 다 모이면 수량 수정과 참여 취소를 숨기고 [배달 과정 보기] 만 보임.
- 방장이 아직 참여하지 않았으면 수량을 고른 뒤 소액 주문서로 감. 소액 주문서에서 배송지를 고르고 20km 안인지 서버 견적으로 확인.
- 주문내역과 주문 상세에도 소분 주문이 나옴. [다시 담기]는 숨김.
- 서버에 남은 요청: `docs/archive/BigCart 소분 구매 서버 요청.md`

## 임의로 결정한 것 / 확인 필요
- 소분 구매 흐름(방 목록~수량 선택)은 하단 탭이 보이게 탭 안 페이지로, 장바구니·소액 주문서·주문 접수는 탭 없는 화면으로 둠.
- 방 상품이 여러 개여도 수량은 첫 상품 기준으로만 고름(시안에 상품별 수량 화면 없음).
- 영수증 수정·삭제·추가·사진 추가는 바텀시트로 만듦(시안은 전체 화면처럼 보임). "주문 금액 X 적용" 문구는 임의.
- 영수증 "중복 품목"은 화면만 있음. ReceiptMatcher 는 아직 중복을 만들지 않음.
- 카테고리 상위 탭(전체·신선·베이커리·생활)과 원형 버블은 기존 칩 유지(6번, 12번).
- 최근 검색어는 메모리에만 둠(앱 끄면 사라짐, 기본 "베이글").
- 주문내역 카드에 배송 시간·상품 이름은 서버 값이 없어 빠짐. 주문내역은 하단 탭 없는 화면 그대로.
- 마이 탭 스탬프 카드는 만들지 않음. 소분 구매 탭 아이콘은 BcIcons.box.
- 주문 번호 표시 형식 "#1024".
- 승인 대기 화면 하단 탭은 시안대로 넣지 않음(1번).
- 주문 상세 [재주문] 은 확인 화면 없이 바로 담음(주문내역 [다시 담기] 만 확인 화면).
- 결제 완료 [배달 준비 보기] → 쇼퍼 홈 배달 탭(13번).
- 기존 테스트(CheckoutViewModelTest, *ScreenshotTest)는 화면이 바뀌어 고쳐야 할 수 있음. 아직 돌리지 않음.

## 남은 TODO
- TODO(B-서버): 소분 구매 API(방 목록·개설·참여·소액 주문·소액 주문 상세), 소분 단가 서버 계산 → `RemoteGroupBuyRepository` 로 `@Binds` 교체. TODO(명세 9장).
- TODO(B-서버): 배송 날짜·시간대 필드(주문서), 주문내역의 배송 시간·상품 이름, 찜 API.
- 소액 주문 상세 화면 없음(주문 접수 화면은 주문 번호만 표시).
- 영수증 중복 품목 판단(ReceiptMatcher), 추가한 품목 서버 전송 필드.
- 테스트·에뮬레이터 확인 전부 남음.
