package com.bigcart.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Figma "Material Symbols Rounded · 24 dp" 아이콘 표를 Compose 아이콘에 맞춘 것.
 * 화면에서는 Icons 를 직접 고르지 말고 여기 이름을 쓴다(피그마 이름과 같게).
 */
object BcIcons {
    val search: ImageVector = Icons.Default.Search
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
    val truck: ImageVector = Icons.Outlined.LocalShipping
    val store: ImageVector = Icons.Outlined.Storefront
    val warning: ImageVector = Icons.Outlined.WarningAmber
    val refresh: ImageVector = Icons.Outlined.Refresh
    val inventory: ImageVector = Icons.Outlined.AssignmentTurnedIn
    val nfc: ImageVector = Icons.Outlined.Nfc
    val checkCircle: ImageVector = Icons.Outlined.CheckCircle
    val receipt: ImageVector = Icons.Outlined.Receipt
    val location: ImageVector = Icons.Outlined.LocationOn
    val clock: ImageVector = Icons.Outlined.Schedule
    val shield: ImageVector = Icons.Outlined.VerifiedUser
    val send: ImageVector = Icons.AutoMirrored.Outlined.Send
    val camera: ImageVector = Icons.Outlined.CameraAlt
    val gallery: ImageVector = Icons.Outlined.PhotoLibrary
    val phone: ImageVector = Icons.Outlined.Phone

    // 상품·카테고리 그림(피그마 홈·AI 장보기 화면 기준)
    val meat: ImageVector = Icons.Outlined.Restaurant
    val bakery: ImageVector = Icons.Outlined.BakeryDining
    val dairy: ImageVector = Icons.Outlined.Egg
    val produce: ImageVector = Icons.Outlined.Eco
    val living: ImageVector = Icons.Outlined.Inventory2
    val drink: ImageVector = Icons.Outlined.LocalDrink
}

/** 상품 썸네일 = 선 아이콘 + 파스텔 배경. 실제 상품 이미지가 생기면 imageUrl 로 교체한다. */
data class ProductArt(val icon: ImageVector, val background: Color)

/**
 * 상품·카테고리 썸네일 그림. 이모지 대신 피그마처럼 Material Symbols 선 아이콘을 쓴다.
 * 카테고리 이름은 기획서 홈 화면 기준.
 */
object ProductVisual {
    val categories: List<Pair<String, ProductArt>> = listOf(
        "정육·수산" to ProductArt(BcIcons.meat, BcColor.ErrorSurface),
        "베이커리" to ProductArt(BcIcons.bakery, BcColor.PinkSurface),
        "유제품" to ProductArt(BcIcons.dairy, BcColor.InfoSurface),
        "채소·과일" to ProductArt(BcIcons.produce, BcColor.SuccessSurface),
        "생활용품" to ProductArt(BcIcons.living, BcColor.Surface),
    )

    private val categoryArt = categories.toMap()

    fun category(category: String): ProductArt = categoryArt[category] ?: ProductArt(BcIcons.inventory, BcColor.InfoSurface)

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
