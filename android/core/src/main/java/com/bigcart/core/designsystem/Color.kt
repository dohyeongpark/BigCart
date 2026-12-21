package com.bigcart.core.designsystem

import androidx.compose.ui.graphics.Color

/** Figma "🎨 Design System" 라이트 팔레트 토큰 (color 그룹). */
object BcColor {
    val Primary = Color(0xFF2647D9)
    val PrimaryPressed = Color(0xFF1D36AF)
    val Accent = Color(0xFFFF4F8A)
    val Navy = Color(0xFF172354)
    val Background = Color(0xFFFFFFFF)
    val Surface = Color(0xFFF2F4F8)
    val Line = Color(0xFFE6E9F0)
    val Text = Color(0xFF191F28)
    val Sub = Color(0xFF6B7684)
    val Disabled = Color(0xFFB0B8C1)
    val Success = Color(0xFF12A150)
    val Error = Color(0xFFE5383B)
    val Info = Color(0xFF2647D9)
    val Neutral = Color(0xFF8B95A1)
    val OnPrimary = Color(0xFFFFFFFF)
    val SuccessText = Color(0xFF087239)
    val ErrorText = Color(0xFFB32032)
    val NeutralText = Color(0xFF596676)
    val SuccessSurface = Color(0xFFE6F7ED)
    val ErrorSurface = Color(0xFFFFF0F2)
    val InfoSurface = Color(0xFFEEF1FF)
    val PinkSurface = Color(0xFFFFEAF2)

    /** InfoSurface 카드 위 진행 막대의 남은 부분(시안 pickingTabScreen). */
    val PrimaryTrack = Color(0xFFDCE3FD)
    val Presentation = Color(0xFFF5F7FE)

    /** 바텀시트 뒤 딤(피그마 시트 화면의 회청색 덮개). navy 30%. */
    val Scrim = Color(0x4D172354)

    // 기획서 화면의 보조 색 (AI 배너 그라데이션, 썸네일 배경)
    val Purple = Color(0xFF7B5CF0)
    val PeachSurface = Color(0xFFFFF1DC)
    val GreenSurface = Color(0xFFEAF7EE)
    /** 상품평 별점(채운 별). 상품평 쓰기 시안 기준. */
    val Star = Color(0xFFC77700)

    // 쇼퍼 회원가입·멤버십 인증 시안(amber = 승인 대기 안내, camera·guide = 카드 촬영 영역)
    val AmberText = Color(0xFF825615)
    val AmberSurface = Color(0xFFFFF4DB)
    val CameraSurface = Color(0xFF172039)
    val GuideLine = Color(0xFFCAD5FF)
}

/** Figma spacing·radius 토큰. */
object BcSpace {
    const val xs = 4
    const val sm = 8
    const val md = 12
    const val lg = 16
}

object BcRadius {
    const val thumbnail = 12
    const val button = 14
    const val card = 16
}
