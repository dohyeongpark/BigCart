package com.bigcart.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * 기획서 화면의 상품 썸네일(파스텔 배경 + 이모지). 실제 상품 이미지가 생기면 imageUrl 로 교체한다.
 * 카테고리 이름은 기획서 홈 화면 기준.
 */
object ProductVisual {
    val categories = listOf(
        "정육·수산" to "🥩",
        "베이커리" to "🥐",
        "유제품" to "🥛",
        "채소·과일" to "🥦",
        "생활용품" to "🧻",
    )

    private val categoryEmoji = categories.toMap()

    fun categoryEmoji(category: String): String = categoryEmoji[category] ?: "🛒"

    /** 상품명 키워드로 이모지를 고른다(표시용). */
    fun emoji(name: String, category: String): String = when {
        "베이글" in name -> "🥯"
        "계란" in name || "특란" in name -> "🥚"
        "요거트" in name -> "🥣"
        "우유" in name -> "🥛"
        "연어" in name || "초밥" in name -> "🍣"
        "아보카도" in name -> "🥑"
        "바나나" in name -> "🍌"
        "삼겹살" in name || "등심" in name || "고기" in name -> "🥩"
        "치킨" in name -> "🍗"
        "라면" in name -> "🍜"
        "생수" in name || "물" == name -> "💧"
        "휴지" in name || "타올" in name -> "🧻"
        "크루아상" in name || "빵" in name -> "🥐"
        "브로콜리" in name || "채소" in name -> "🥦"
        else -> categoryEmoji(category)
    }

    private val backgrounds = listOf(BcColor.PeachSurface, BcColor.PinkSurface, BcColor.InfoSurface, BcColor.GreenSurface, BcColor.Presentation)

    fun background(id: Long): Color = backgrounds[(id % backgrounds.size).toInt()]
}
