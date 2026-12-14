# 상품 카테고리 탭 정리 (서버 DB 기준, 2026-12-14)

고객 앱의 홈 카테고리 줄과 카테고리 탭을 서버 DB 상품 카테고리에 맞춘 작업을 정리한 문서다. "전"은 커밋 `5ad6a55`(로그인 작업까지 반영된 master), "후"는 이번 작업(아직 커밋 전)이다.

## 목차

1. [개요](#1-개요)
2. [상위 탭 전후 비교](#2-상위-탭-전후-비교)
3. [DB 하위 카테고리 24개 → 상위 탭 대응](#3-db-하위-카테고리-24개--상위-탭-대응)
4. [화면 동작 전후 비교](#4-화면-동작-전후-비교)
5. [스냅샷 전후](#5-스냅샷-전후)
6. [코드 구조](#6-코드-구조)
7. [서버 API 와의 관계](#7-서버-api-와의-관계)
8. [남은 일](#8-남은-일)

## 1. 개요

**기준 자료**

| 자료 | 내용 |
|---|---|
| `server/src/main/resources/db/03_seed_product.sql` | 상품 405개, `product.category` 하위 카테고리 24개 |
| `docs/BigCart DB 설계.md` "상위 탭" 표 | 하위 24개를 앱 상위 탭 9개로 묶는 표. 문서에 "최종 확정, 앱 반영 전"으로 적혀 있음 |
| 커밋 `4fc1e8a` (박도형) | "카테고리 재정리와 앱 상위 탭 매핑 확정 (catalog_version 6)": 채소·과일 → 채소/과일, 소스·오일 → 오일/소스·조미료로 나누고 위 표를 추가 |
| `server/.../catalog/service/CatalogServiceImpl.java` | A01 카탈로그에서 푸드코트 제외(`EXCLUDED_CATEGORIES`) |

**결정**

- DB 에는 하위 카테고리만 있다. 앱 탭은 DB 설계 문서의 **상위 탭 9개**를 쓰고, 탭 안에서 하위 카테고리로 한 번 더 거른다.
- 하위 카테고리 이름은 DB `product.category` 값과 **글자까지 같게** 둔다(가운뎃점 `·` 포함).
- **푸드코트(14개)는 제외**한다. 진열대 상품이 아니라 카운터 주문 메뉴라서, 서버 카탈로그와 DB 설계 문서 모두 별도 주문 흐름이 생길 때까지 뺀다.
- 홈 카테고리 줄은 피그마 홈처럼 **한 줄**을 유지하고, 9개라 가로 스크롤로 바꿨다.
- 상위 탭 순서는 피그마 홈의 앞 4개(정육·수산, 베이커리, 유제품, 채소·과일)를 그대로 두고, 새 탭을 그 뒤에, 생활용품을 맨 끝에 둔다.

## 2. 상위 탭 전후 비교

| # | 전 (5개, 기획서·피그마 이름) | 후 (9개, DB 설계 문서) | 묶인 하위 카테고리 | 상품 수 | 비고 |
|---|---|---|---|---:|---|
| 1 | 정육·수산 | 정육·수산 | 정육, 가공육, 수산, 계란 | 56 | 하위 4개 연결 |
| 2 | 베이커리 | 베이커리 | 베이커리, 시리얼 | 17 | 시리얼 추가 |
| 3 | 유제품 | 유제품 | 유제품 | 37 | 계란은 정육·수산으로 이동 |
| 4 | 채소·과일 | 채소·과일 | 채소, 과일 | 37 | 하위 2개 연결 |
| 5 | — | **간편식** 🆕 | 간편식, 통조림, 두부·반찬, 면·곡물 | 62 | 새 탭 |
| 6 | — | **간식** 🆕 | 과자·스낵, 견과류, 건과일, 디저트, 건강식품 | 43 | 새 탭 |
| 7 | — | **음료** 🆕 | 생수·음료, 커피·차 | 44 | 새 탭 |
| 8 | — | **양념·오일** 🆕 | 소스·조미료, 오일 | 56 | 새 탭 |
| 9 | 생활용품 | 생활용품 | 생활용품 | 39 | 그대로 |
| — | — | (제외) 푸드코트 | 푸드코트 | 14 | 탭·AI 카탈로그 모두 제외 |

전에는 탭 이름이 곧 가짜 상품의 `category` 값이었다(예: 연어 = "정육·수산"). 그래서 DB 값(연어 = "수산")과 맞지 않았다. 지금은 상품이 DB 하위 카테고리를 갖고, 탭이 그것들을 묶는다.

## 3. DB 하위 카테고리 24개 → 상위 탭 대응

아이콘은 `BcIcons`(Material Icons Outlined), 배경은 `BcColor` 토큰이다. 상품 썸네일에 하위 카테고리 그림을 쓴다.

| 하위 카테고리 (DB) | 상품 수 | 상위 탭 | 아이콘 (`BcIcons`) | Material 아이콘 | 배경 (`BcColor`) | 전 |
|---|---:|---|---|---|---|---|
| 정육 | 13 | 정육·수산 | `meat` | Restaurant | ErrorSurface | "정육·수산"으로 합쳐 있었음 |
| 가공육 | 20 | 정육·수산 | `processedMeat` 🆕 | LunchDining | ErrorSurface | 없음 |
| 수산 | 17 | 정육·수산 | `fish` 🆕 | SetMeal | InfoSurface | "정육·수산"으로 합쳐 있었음 |
| 계란 | 6 | 정육·수산 | `egg` 🆕 | EggAlt | PeachSurface | 특란이 "유제품"에 있었음 |
| 베이커리 | 8 | 베이커리 | `bakery` | BakeryDining | PinkSurface | 있음 |
| 시리얼 | 9 | 베이커리 | `cereal` 🆕 | BreakfastDining | PeachSurface | 없음 |
| 유제품 | 37 | 유제품 | `dairy` | Egg | InfoSurface | 있음 |
| 채소 | 17 | 채소·과일 | `produce` | Eco | SuccessSurface | "채소·과일"로 합쳐 있었음 |
| 과일 | 20 | 채소·과일 | `fruit` 🆕 | Spa | PinkSurface | "채소·과일"로 합쳐 있었음 |
| 간편식 | 39 | 간편식 | `readyMeal` 🆕 | Microwave | PeachSurface | 없음 |
| 통조림 | 11 | 간편식 | `canned` 🆕 | TakeoutDining | Surface | 없음 |
| 두부·반찬 | 6 | 간편식 | `sideDish` 🆕 | SoupKitchen | GreenSurface | 없음 |
| 면·곡물 | 6 | 간편식 | `grain` 🆕 | RiceBowl | Surface | 없음 |
| 과자·스낵 | 12 | 간식 | `snack` 🆕 | Cookie | PinkSurface | 없음 |
| 견과류 | 12 | 간식 | `nut` 🆕 | Park | GreenSurface | 없음 |
| 건과일 | 7 | 간식 | `driedFruit` 🆕 | WbSunny | PeachSurface | 없음 |
| 디저트 | 6 | 간식 | `dessert` 🆕 | Icecream | PinkSurface | 없음 |
| 건강식품 | 6 | 간식 | `health` 🆕 | Medication | SuccessSurface | 없음 |
| 생수·음료 | 27 | 음료 | `drink` | LocalDrink | InfoSurface | 없음(우유 그림에만 사용) |
| 커피·차 | 17 | 음료 | `coffee` 🆕 | LocalCafe | PeachSurface | 없음 |
| 소스·조미료 | 42 | 양념·오일 | `sauce` 🆕 | DinnerDining | ErrorSurface | 없음 |
| 오일 | 14 | 양념·오일 | `oil` 🆕 | Opacity | PeachSurface | 없음 |
| 생활용품 | 39 | 생활용품 | `living` | Inventory2 | Surface | 있음 |
| 푸드코트 | 14 | (제외) | — | — | — | 없음 |

합계 405개 = 탭에 들어가는 391개 + 푸드코트 14개.

상위 탭 그림(홈 줄·칩)은 정육·수산 `meat`, 베이커리 `bakery`, 유제품 `dairy`, 채소·과일 `produce`, 간편식 `readyMeal`, 간식 `snack`, 음료 `coffee`, 양념·오일 `sauce`, 생활용품 `living` 이다.

## 4. 화면 동작 전후 비교

| 항목 | 전 (`5ad6a55`) | 후 |
|---|---|---|
| 홈 카테고리 줄 | `Row` + `SpaceBetween` 로 5칸 고정, 화면 폭에 맞춰 퍼짐 | `LazyRow` 가로 스크롤, 칸 폭 64dp 고정. 9칸 중 5칸 반이 보여서 옆에 더 있음을 알림 |
| 카테고리 화면 상위 칩 줄 | `LazyRow` "전체" + 5개 | "전체" + 9개. 홈에서 고른 탭이 화면 밖이면 그 칩까지 미리 스크롤(`initialFirstVisibleItemIndex`) |
| 하위 탭 줄 | 없음 | 🆕 하위 카테고리가 2개 이상인 탭(유제품·생활용품 제외 7개)에서 칩 아래 글자 탭 줄: "전체 · 하위1 · 하위2 …". 고르면 Navy 굵은 글자 + 밑줄 |
| 같은 탭 다시 선택·화면 재진입 | 같은 탭이면 다시 불러오지 않음 | 같음. 고른 하위 탭도 유지 |
| 오류 "다시 시도" | `select(category)` 재호출 | `retry()` 로 지금 탭·하위 탭 그대로 다시 불러옴 |
| 상품 썸네일 아이콘 | 상품명 키워드 또는 탭 이름 5개 중 하나 | 상품명 키워드가 없으면 **하위 카테고리 23개 그림** |
| 고객 가짜 상품 | 12개(기획서 화면 상품) | 81개 = 기획서 12개 + DB 시드에서 하위 카테고리마다 3개(69개) |
| 기획서 상품 12개의 카테고리 | 탭 이름(정육·수산, 채소·과일 등) | DB 하위 이름(연어=수산, 삼겹살=정육, 특란=계란, 아보카도·바나나=과일, 브로콜리=채소) |
| AI 가짜 카탈로그(`FakeCatalogSeeder`) | 12개 | 81개. 시드 상품은 시드 `tags` 를 키워드로 사용 |
| 카탈로그 DTO | `unitDesc` 없음 | 서버 `CatalogItemDto.unitDesc` 에 맞춰 `unitDesc` 추가 |

가짜 시드 상품의 `id` 는 기획서 상품(1~12)과 겹치지 않게 `1000 + 시드 id` 다. 이름·가격·용량은 시드 그대로이고, 주문 수(900, 730, 560)는 가짜 값이다.

## 5. 스냅샷 전후

전 이미지는 `git show 5ad6a55:android/customer/src/test/snapshots/images/...` 로 꺼내 `category-before/` 에 두었다. 후 이미지는 `code/customer/` 의 현재 스냅샷이다.

### 홈

| 전 | 후 |
|---|---|
| <img src="category-before/home.png" width="240"> | <img src="code/customer/home.png" width="240"> |

카테고리 줄이 5칸 고정에서 가로 스크롤(정육·수산 … 간편식, 오른쪽 끝에 간식이 걸쳐 보임)로 바뀌었다.

### 카테고리 화면 (전체)

| 전 | 후 |
|---|---|
| <img src="category-before/category.png" width="240"> | <img src="code/customer/category.png" width="240"> |

첫 화면 모습은 같다. 칩 줄을 옆으로 넘기면 간편식·간식·음료·양념·오일·생활용품이 이어진다. 목록 아래쪽에 시드 상품 69개가 추가로 이어진다.

### 유제품 탭

| 전 | 후 |
|---|---|
| <img src="category-before/category_dairy.png" width="240"> | <img src="code/customer/category_dairy.png" width="240"> |

전에는 특란이 유제품에 있었고 상품이 3개였다. 지금은 특란이 계란(정육·수산 탭)으로 가고, 시드 유제품 3개가 더해졌다. 하위 카테고리가 하나라 하위 탭 줄은 없다.

### 새 탭: 간식 (하위 탭 줄)

| 간식 · 전체 (신규) | 간식 · 견과류 (신규) |
|---|---|
| <img src="code/customer/category_snack.png" width="240"> | <img src="code/customer/category_snack_nut.png" width="240"> |

칩 줄은 "간식"까지 스크롤된 상태로 열린다. 아래 글자 탭에서 견과류를 고르면 견과류만 보인다.

## 6. 코드 구조

### 상위 탭·하위 묶음 정의 (`core/designsystem/Catalog.kt`)

```kotlin
object ProductVisual {
    // 앱 카테고리 탭(상위 탭 9개). DB 에는 하위 카테고리만 있고, DB 설계 문서의 "상위 탭" 표대로 묶는다.
    val groups: List<Pair<String, List<String>>> = listOf(
        "정육·수산" to listOf("정육", "가공육", "수산", "계란"),
        "베이커리" to listOf("베이커리", "시리얼"),
        "유제품" to listOf("유제품"),
        "채소·과일" to listOf("채소", "과일"),
        "간편식" to listOf("간편식", "통조림", "두부·반찬", "면·곡물"),
        "간식" to listOf("과자·스낵", "견과류", "건과일", "디저트", "건강식품"),
        "음료" to listOf("생수·음료", "커피·차"),
        "양념·오일" to listOf("소스·조미료", "오일"),
        "생활용품" to listOf("생활용품"),
    )

    /** 상위 탭 그림(홈 카테고리 줄·탭 칩). */
    val categories: List<Pair<String, ProductArt>> = listOf(
        "정육·수산" to ProductArt(BcIcons.meat, BcColor.ErrorSurface),
        // … 9개
    )

    /** 하위 카테고리(DB product.category) 그림. 상품 썸네일에 쓴다. */
    private val subcategoryArt: Map<String, ProductArt> = mapOf( /* 23개 */ )

    /** 상위 탭의 하위 카테고리. 하위 카테고리 이름을 넣으면 그 하나. */
    fun subcategoriesOf(tab: String): List<String> = groupMap[tab] ?: listOf(tab)

    /** productCategory(DB 하위 카테고리)가 filter(상위 탭 또는 하위 카테고리)에 드는지. 빈 값은 전체. */
    fun matches(filter: String?, productCategory: String): Boolean =
        filter.isNullOrBlank() || productCategory in subcategoriesOf(filter)

    fun category(category: String): ProductArt =
        subcategoryArt[category] ?: categoryArt[category] ?: ProductArt(BcIcons.inventory, BcColor.InfoSurface)
}
```

- 전에는 `categories` 하나(탭 이름 5개 + 그림)만 있었다. 지금은 **상위 탭 묶음(`groups`)**, **상위 탭 그림(`categories`)**, **하위 그림(`subcategoryArt`)** 으로 나눴다.
- 홈·칩은 `categories` 를, 하위 탭 줄은 `subcategoriesOf(탭)` 을, 가짜 저장소 필터는 `matches()` 를 쓴다. 탭 묶음을 바꿀 때는 `groups` 와 `categories` 만 고치면 된다.

### 카테고리 화면 상태 흐름 (`customer/ui/category/CategoryScreen.kt`)

```
CategoryUiState(category = 상위 탭 또는 "" , sub = 하위 카테고리 또는 null, products)

홈에서 탭 누름 ─▶ CategoryScreen(initialCategory)
                    ├─ 칩 줄 시작 위치 = 그 탭 (initialFirstVisibleItemIndex)
                    └─ vm.select(탭)  ─▶ sub = null ─▶ load()

상위 칩 누름     ─▶ vm.select(탭)      ─▶ sub = null ─▶ load()
하위 글자 탭     ─▶ vm.selectSub(하위)  ─────────────▶ load()
오류 다시 시도   ─▶ vm.retry()        ─────────────▶ load()

load(): repo.getProducts(storeId, category = sub ?: 탭 ("" 이면 null), keyword = null, page = 0)
```

- 같은 탭을 다시 고르거나 화면에 다시 들어와도, 목록이 이미 있으면 다시 불러오지 않고 고른 하위 탭을 유지한다.
- 하위 탭 줄은 `subcategoriesOf(탭).size > 1` 일 때만 보인다.

### 바뀐 파일

| 파일 | 바뀐 내용 | 이유 |
|---|---|---|
| `core/.../designsystem/Catalog.kt` | `groups`·`categories`(9)·`subcategoryArt`(23)·`subcategoriesOf`·`matches`, `BcIcons` 17개 추가 | 상위 탭·하위 카테고리 정의를 한곳에 |
| `core/.../network/dto/CatalogDto.kt` | `unitDesc` 추가 | 서버 `CatalogItemDto` 와 필드 맞춤 |
| `core/.../network/api/ProductApi.kt` | `category` 쿼리 설명 + `TODO(B-서버)` | 상품 목록 API 의 category 값 기준 미정 |
| `customer/.../ui/home/HomeScreen.kt` | `CategoryRow` → `LazyRow` 가로 스크롤 | 9개 탭 |
| `customer/.../ui/category/CategoryScreen.kt` | `sub` 상태, `selectSub`·`retry`·`load`, 하위 글자 탭 줄, 칩 자동 스크롤 | 하위 카테고리 거르기 |
| `customer/.../data/fake/FakeRepositories.kt` | 기획서 상품 카테고리를 DB 이름으로, 시드 상품 69개, 필터를 `matches()` 로 | 서버 없이 모든 탭 확인 |
| `ai/.../data/FakeCatalogSeeder.kt` | 같은 상품 81개 + 시드 태그 키워드 | AI 장보기 가짜 카탈로그도 DB 기준 |
| `customer/src/test/.../CustomerScreenshotTest.kt` | 필터를 `matches()` 로, `category_snack`·`category_snack_nut` 추가 | 새 탭·하위 탭 스냅샷 |

## 7. 서버 API 와의 관계

| API | 서버 상태 | 앱 상태 | 차이·결정 필요 |
|---|---|---|---|
| `GET /api/catalog?version=` (A01) | 있음. 304 지원, 푸드코트 제외 | `CatalogResponse(version, items)` | 필드 같음. 서버에만 있던 `unitDesc` 를 앱에 추가함. `category` 는 하위 카테고리 값 |
| `GET /api/products?storeId=&category=&keyword=&page=` | **없음** | Retrofit 인터페이스만 있음, 가짜 저장소로 동작 | `category` 에 **상위 탭 이름**("간식")을 받을지, **하위 카테고리 이름**("견과류")을 받을지 정해야 함 |
| 카테고리 목록 API | 없음 | 앱이 `ProductVisual.groups` 로 고정 | 서버가 묶음표를 주면 앱은 그 순서·이름을 따르도록 바꿀 수 있음 |

**지금 앱의 동작**: 상위 칩을 고르면 탭 이름("간식")을, 하위 탭을 고르면 하위 이름("견과류")을 `category` 로 보낸다. 서버가 둘 다 받아 주면(상위 이름이면 묶인 하위 전체, 하위 이름이면 그 하나) 앱을 고치지 않아도 된다.

`TODO(B-서버)`: 상품 목록 API 에서 `category` 값을 어떻게 받을지 박도형님과 정한다. 하위 카테고리 여러 개(`category=과자·스낵&category=견과류…`)로 정하면, 앱의 `load()` 가 `subcategoriesOf(탭)` 을 넘기도록 바꾼다.

## 8. 남은 일

- [ ] 상품 목록 API `category` 기준 확정 (박도형님, API 명세 회의 때)
- [ ] 푸드코트 주문 흐름이 생기면 탭 추가 여부 결정
- [ ] 에뮬레이터에서 홈 → 카테고리 이동, 하위 탭 스크롤 직접 확인
- [ ] 실서버 연결 후 가짜 시드 상품(1000번대 id) 제거
