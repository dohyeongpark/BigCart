package com.bigcart.shopper.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.model.OrderStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------- 표시용 변환 (계산·상태 판단 없음) ----------------

private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
private val koreanTime = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREA)

/** 서버 ISO 시각 → "17:02". 형식이 다르면 원문 그대로. */
fun formatHm(iso: String?): String = iso?.let { runCatching { LocalDateTime.parse(it).format(hhmm) }.getOrDefault(it) }.orEmpty()

/** 서버 ISO 시각 → "오후 6:02". */
fun formatKoreanTime(iso: String?): String =
    iso?.let { runCatching { LocalDateTime.parse(it).format(koreanTime) }.getOrDefault(it) }.orEmpty()

/** 서버 ISO 시각 → "오늘 오후 6:02", 다른 날이면 "12월 12일 오후 6:02". 형식이 다르면 원문 그대로. */
fun formatDayTime(iso: String?, today: LocalDate = LocalDate.now()): String = iso?.let {
    runCatching {
        val t = LocalDateTime.parse(it)
        val day = if (t.toLocalDate() == today) "오늘" else "${t.monthValue}월 ${t.dayOfMonth}일"
        "$day ${t.format(koreanTime)}"
    }.getOrDefault(it)
}.orEmpty()

private val monthDay = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREA)
private val monthDayOfWeek = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREA)

/**
 * 서버 날짜(yyyy-MM-dd) 두 개 → 하루면 "12월 19일 (토)", 여러 날이면 "12월 14일 – 12월 20일".
 * [withYear] 면 앞에 연도를 붙이고, 끝 날짜는 해가 바뀔 때만 붙인다. 형식이 다르면 원문 그대로.
 */
fun formatDateRange(start: String, end: String, withYear: Boolean = false): String = runCatching {
    val s = LocalDate.parse(start)
    val e = LocalDate.parse(end)
    val year = if (withYear) "${s.year}년 " else ""
    if (s == e) return@runCatching year + s.format(monthDayOfWeek)
    val endYear = if (withYear && s.year != e.year) "${e.year}년 " else ""
    "$year${s.format(monthDay)} – $endYear${e.format(monthDay)}"
}.getOrDefault(if (start == end) start else "$start – $end")

/** 서버 status 를 쇼퍼 입장 문구로 바꾼다(표시만). */
val OrderStatus.shopperLabel: String
    get() = when (this) {
        OrderStatus.PLACED -> "수락 대기"
        OrderStatus.ASSIGNED -> "매장 이동"
        OrderStatus.SHOPPING -> "장보는 중"
        OrderStatus.PAID -> "결제 완료"
        OrderStatus.DELIVERING -> "배송 중"
        OrderStatus.COMPLETED -> "배달 완료"
        OrderStatus.CANCELED -> "취소됨"
    }

/** 구역 순서를 서버가 준 순서대로 유지하며 묶는다. */
fun <T> List<T>.groupByZone(zone: (T) -> String): List<Pair<String, List<T>>> =
    groupBy(zone).toList()

// ---------------- 공통 UI ----------------

/** 피그마 우측 상단 "쇼퍼 모드" 배지: 연분홍 알약 + 남색 글자. */
@Composable
fun ShopperModeBadge(modifier: Modifier = Modifier) {
    Text(
        "쇼퍼 모드",
        style = BcType.label12,
        color = BcColor.Navy,
        modifier = modifier.clip(CircleShape).background(BcColor.PinkSurface).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
    )
}

/** 서버 구역 이름 "냉장 · 유제품 구역" → 피그마 제목 "냉장 · 유제품"(표시만). */
fun zoneTitle(zone: String): String = zone.removeSuffix(" 구역")

/** "우유" → "우유를", "베이글 12입" → "베이글 12입을". 한글 받침으로 목적격 조사를 고른다(숫자·영문은 "를"). */
fun withObjectParticle(word: String): String {
    val last = word.trimEnd().lastOrNull() ?: return word
    val hasFinal = last in '가'..'힣' && (last - '가') % 28 != 0
    return word + if (hasFinal) "을" else "를"
}

/** 기획서 ⑤ 상단: (뒤로) + 왼쪽 정렬 제목 + 쇼퍼 모드 배지 + (선택) 동작. */
@Composable
fun ShopperTopBar(title: String, onBack: (() -> Unit)?, showMode: Boolean = true, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(BcColor.Background).statusBarsPadding().height(56.dp)
            .padding(start = if (onBack == null) BcSpace.lg.dp else BcSpace.xs.dp, end = BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        if (onBack != null) IconBox(BcIcons.back, "뒤로", onBack)
        Text(title, style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
        if (showMode) ShopperModeBadge()
        actions()
        Spacer(Modifier.size(BcSpace.xs.dp))
    }
}
