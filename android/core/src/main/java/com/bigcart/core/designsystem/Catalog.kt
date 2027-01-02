package com.bigcart.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Icecream
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.TakeoutDining
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.SoupKitchen
import androidx.compose.material.icons.outlined.RiceBowl
import androidx.compose.material.icons.outlined.BreakfastDining
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Microwave
import androidx.compose.material.icons.outlined.EggAlt
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SetMeal
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 시안의 선 아이콘(24dp, 두께 2, 둥근 끝). 색은 Icon 의 tint 로 정한다. */
private fun lineIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

/**
 * Figma "Material Symbols Rounded · 24 dp" 아이콘 표를 Compose 아이콘에 맞춘 것.
 * 화면에서는 Icons 를 직접 고르지 말고 여기 이름을 쓴다(피그마 이름과 같게).
 */
object BcIcons {
    val search: ImageVector = Icons.Default.Search
    val zoomIn: ImageVector = Icons.Default.Add
    val zoomOut: ImageVector = Icons.Default.Remove
    val notifications: ImageVector = Icons.Outlined.Notifications
    val back: ImageVector = Icons.AutoMirrored.Filled.ArrowBack
    val home: ImageVector = Icons.Outlined.Home
    val person: ImageVector = Icons.Outlined.Person
    val check: ImageVector = Icons.Default.Check
    val close: ImageVector = Icons.Default.Close
    val cart: ImageVector = Icons.Outlined.ShoppingCart
    val addCart: ImageVector = Icons.Outlined.AddShoppingCart
    val orders: ImageVector = Icons.AutoMirrored.Outlined.ReceiptLong
    val sparkle: ImageVector = Icons.Outlined.StarOutline
    val category: ImageVector = Icons.Outlined.Category
    val arrow: ImageVector = Icons.AutoMirrored.Filled.ArrowForward
    val down: ImageVector = Icons.Default.KeyboardArrowDown
    val up: ImageVector = Icons.Default.KeyboardArrowUp
    val previous: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft
    val next: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight
    val truck: ImageVector = Icons.Outlined.LocalShipping
    val store: ImageVector = Icons.Outlined.Storefront
    val warning: ImageVector = Icons.Outlined.WarningAmber
    val refresh: ImageVector = Icons.Outlined.Refresh
    val inventory: ImageVector = Icons.Outlined.AssignmentTurnedIn
    val checkCircle: ImageVector = Icons.Outlined.CheckCircle
    val receipt: ImageVector = Icons.Outlined.Receipt
    val location: ImageVector = Icons.Outlined.LocationOn
    val clock: ImageVector = Icons.Outlined.Schedule
    val shield: ImageVector = Icons.Outlined.VerifiedUser
    val send: ImageVector = Icons.AutoMirrored.Outlined.Send
    val camera: ImageVector = Icons.Outlined.CameraAlt
    val gallery: ImageVector = Icons.Outlined.PhotoLibrary
    val phone: ImageVector = Icons.Outlined.Phone
    val directions: ImageVector = Icons.Outlined.Directions
    val box: ImageVector = Icons.Outlined.Inventory2
    val groups: ImageVector = Icons.Outlined.Groups
    val history: ImageVector = Icons.Outlined.History
    val help: ImageVector = Icons.AutoMirrored.Outlined.HelpOutline
    val logout: ImageVector = Icons.AutoMirrored.Outlined.Logout
    val chevron: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight
    /** 카테고리 상품 보기 전환: 카드(2열) / 리스트. */
    val gridView: ImageVector = Icons.Outlined.GridView
    val listView: ImageVector = Icons.AutoMirrored.Outlined.ViewList

    // 고객 하단 탭 전용(시안 update "01_소분구매_방목록")
    val navHome: ImageVector = lineIcon("NavHome", "M3 10L12 3L21 10V21H15V14H9V21H3Z")
    val navCategory: ImageVector = lineIcon("NavCategory", "M4 4H10V10H4ZM14 4H20V10H14ZM4 14H10V20H4ZM14 14H20V20H14Z")
    val navAi: ImageVector = lineIcon("NavAi", "M12 3L14 9L20 11L14 13L12 19L10 13L4 11L10 9ZM19 2V8M16 5H22")
    val navGroupBuy: ImageVector =
        lineIcon("NavGroupBuy", "M12 4L20 8V17L12 21L4 17V8ZM4 8L12 12L20 8M12 12V21M8 6L16 10V14")
    val navMy: ImageVector =
        lineIcon("NavMy", "M8 8A4 4 0 1 1 16 8A4 4 0 1 1 8 8ZM4 21V19C4 16.5 7.5 14.5 12 14.5S20 16.5 20 19V21")

    // 상품·카테고리 그림(피그마 홈·AI 장보기 화면 기준)
    val meat: ImageVector = Icons.Outlined.Restaurant
    val bakery: ImageVector = Icons.Outlined.BakeryDining
    val dairy: ImageVector = Icons.Outlined.Egg
    val produce: ImageVector = Icons.Outlined.Eco
    val living: ImageVector = Icons.Outlined.Inventory2
    val drink: ImageVector = Icons.Outlined.LocalDrink
    val fish: ImageVector = Icons.Outlined.SetMeal
    val fruit: ImageVector = Icons.Outlined.Spa
    val egg: ImageVector = Icons.Outlined.EggAlt
    val readyMeal: ImageVector = Icons.Outlined.Microwave
    val coffee: ImageVector = Icons.Outlined.LocalCafe
    val snack: ImageVector = Icons.Outlined.Cookie
    val nut: ImageVector = Icons.Outlined.Park
    val driedFruit: ImageVector = Icons.Outlined.WbSunny
    val cereal: ImageVector = Icons.Outlined.BreakfastDining
    val grain: ImageVector = Icons.Outlined.RiceBowl
    val sideDish: ImageVector = Icons.Outlined.SoupKitchen
    val processedMeat: ImageVector = Icons.Outlined.LunchDining
    val canned: ImageVector = Icons.Outlined.TakeoutDining
    val oil: ImageVector = Icons.Outlined.Opacity
    val sauce: ImageVector = Icons.Outlined.DinnerDining
    val health: ImageVector = Icons.Outlined.Medication
    val dessert: ImageVector = Icons.Outlined.Icecream
}

/** 상품 썸네일 = 선 아이콘 + 파스텔 배경. 실제 상품 이미지가 생기면 imageUrl 로 교체한다. */
data class ProductArt(val icon: ImageVector, val background: Color)

/**
 * 상품·카테고리 썸네일 그림. 이모지 대신 피그마처럼 Material Symbols 선 아이콘을 쓴다.
 * 카테고리 이름은 기획서 홈 화면 기준.
 */
object ProductVisual {
    /**
     * 앱 카테고리 탭(상위 탭 9개). 서버 DB 에는 하위 카테고리(product.category 24개)만 있고,
     * docs 아래 "BigCart DB 설계.md" 의 "상위 탭" 표(최종 확정)대로 묶는다. 하위 이름은 DB 값과 글자까지 같아야 한다.
     * 푸드코트는 카탈로그·카테고리 탭에서 뺀다(같은 문서). 앞 4개는 피그마 홈 순서, 생활용품은 맨 뒤.
     */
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
        "베이커리" to ProductArt(BcIcons.bakery, BcColor.PinkSurface),
        "유제품" to ProductArt(BcIcons.dairy, BcColor.InfoSurface),
        "채소·과일" to ProductArt(BcIcons.produce, BcColor.SuccessSurface),
        "간편식" to ProductArt(BcIcons.readyMeal, BcColor.PeachSurface),
        "간식" to ProductArt(BcIcons.snack, BcColor.PinkSurface),
        "음료" to ProductArt(BcIcons.coffee, BcColor.InfoSurface),
        "양념·오일" to ProductArt(BcIcons.sauce, BcColor.PeachSurface),
        "생활용품" to ProductArt(BcIcons.living, BcColor.Surface),
    )

    /** 하위 카테고리(DB product.category) 그림. 상품 썸네일에 쓴다. */
    private val subcategoryArt: Map<String, ProductArt> = mapOf(
        "정육" to ProductArt(BcIcons.meat, BcColor.ErrorSurface),
        "가공육" to ProductArt(BcIcons.processedMeat, BcColor.ErrorSurface),
        "수산" to ProductArt(BcIcons.fish, BcColor.InfoSurface),
        "계란" to ProductArt(BcIcons.egg, BcColor.PeachSurface),
        "베이커리" to ProductArt(BcIcons.bakery, BcColor.PinkSurface),
        "시리얼" to ProductArt(BcIcons.cereal, BcColor.PeachSurface),
        "유제품" to ProductArt(BcIcons.dairy, BcColor.InfoSurface),
        "채소" to ProductArt(BcIcons.produce, BcColor.SuccessSurface),
        "과일" to ProductArt(BcIcons.fruit, BcColor.PinkSurface),
        "간편식" to ProductArt(BcIcons.readyMeal, BcColor.PeachSurface),
        "통조림" to ProductArt(BcIcons.canned, BcColor.Surface),
        "두부·반찬" to ProductArt(BcIcons.sideDish, BcColor.GreenSurface),
        "면·곡물" to ProductArt(BcIcons.grain, BcColor.Surface),
        "과자·스낵" to ProductArt(BcIcons.snack, BcColor.PinkSurface),
        "견과류" to ProductArt(BcIcons.nut, BcColor.GreenSurface),
        "건과일" to ProductArt(BcIcons.driedFruit, BcColor.PeachSurface),
        "디저트" to ProductArt(BcIcons.dessert, BcColor.PinkSurface),
        "건강식품" to ProductArt(BcIcons.health, BcColor.SuccessSurface),
        "생수·음료" to ProductArt(BcIcons.drink, BcColor.InfoSurface),
        "커피·차" to ProductArt(BcIcons.coffee, BcColor.PeachSurface),
        "소스·조미료" to ProductArt(BcIcons.sauce, BcColor.ErrorSurface),
        "오일" to ProductArt(BcIcons.oil, BcColor.PeachSurface),
        "생활용품" to ProductArt(BcIcons.living, BcColor.Surface),
    )

    private val groupMap = groups.toMap()
    private val categoryArt = categories.toMap()

    /** 상위 탭의 하위 카테고리. 하위 카테고리 이름을 넣으면 그 하나. */
    fun subcategoriesOf(tab: String): List<String> = groupMap[tab] ?: listOf(tab)

    /** [productCategory](DB 하위 카테고리)가 [filter](상위 탭 또는 하위 카테고리)에 드는지. 빈 값은 전체. */
    fun matches(filter: String?, productCategory: String): Boolean =
        filter.isNullOrBlank() || productCategory in subcategoriesOf(filter)
    fun category(category: String): ProductArt =
        subcategoryArt[category] ?: categoryArt[category] ?: ProductArt(BcIcons.inventory, BcColor.InfoSurface)

    /** 상품명 키워드로 그림을 고른다(표시용). 피그마 예시: 베이글=베이커리, 특란=달걀, 요거트=식기, 우유=병. */
    fun art(name: String, category: String = ""): ProductArt = when {
        "베이글" in name || "크루아상" in name || "빵" in name -> ProductArt(BcIcons.bakery, BcColor.PinkSurface)
        "계란" in name || "특란" in name -> ProductArt(BcIcons.dairy, BcColor.InfoSurface)
        "요거트" in name -> ProductArt(BcIcons.meat, BcColor.SuccessSurface)
        "우유" in name || "생수" in name -> ProductArt(BcIcons.drink, BcColor.InfoSurface)
        "연어" in name || "삼겹살" in name || "등심" in name || "고기" in name || "치킨" in name -> ProductArt(BcIcons.meat, BcColor.ErrorSurface)
        "아보카도" in name || "바나나" in name || "브로콜리" in name || "채소" in name -> ProductArt(BcIcons.produce, BcColor.SuccessSurface)
        "휴지" in name || "화장지" in name || "타올" in name -> ProductArt(BcIcons.living, BcColor.Surface)
        else -> category(category)
    }
}
