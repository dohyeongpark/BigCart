package com.bigcart.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bigcart.core.R

/**
 * Figma BigCart 텍스트 스타일.
 * 본문 글꼴은 Noto Sans KR 이다. 안드로이드 기본 한글 글꼴(Noto Sans CJK KR)과 같은 계열이라
 * 용량을 줄이려고 기본 글꼴을 쓰고, 브랜드 글꼴 Jua 만 앱에 넣었다(OFL).
 */
val Jua = FontFamily(Font(R.font.jua_regular))

private val tracking = (-0.01).em // -0.15px

object BcType {
    /** 쇼퍼 하단 탭 화면 제목(시안 pickingTabScreen 등). */
    val title24 = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val title20 = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val title18 = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val body15Medium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = tracking)
    val body15Regular = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal, letterSpacing = tracking)
    val body14Medium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = tracking)
    val body14Regular = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = tracking)
    /** 쇼퍼 멤버십 시안 StatusNotice 제목(14 굵게). */
    val label14 = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val caption12 = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, letterSpacing = tracking)
    val label12 = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val caption11 = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = tracking)
    /** 쇼퍼 정산 내역 시안의 합계 금액(28 굵게). */
    val amount28 = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val brand = TextStyle(fontFamily = Jua, fontSize = 44.sp, lineHeight = 48.sp)
    val marketing = TextStyle(fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp)

    /** 기획서 가격 표기(굵은 가격). */
    val price = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
    val priceLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = tracking)
}

internal val BcTypography = Typography(
    titleLarge = BcType.title20,
    titleMedium = BcType.title18,
    titleSmall = BcType.body15Medium,
    bodyLarge = BcType.body15Regular,
    bodyMedium = BcType.body14Regular,
    bodySmall = BcType.caption12,
    labelLarge = BcType.body14Medium,
    labelMedium = BcType.label12,
    labelSmall = BcType.caption11,
)
