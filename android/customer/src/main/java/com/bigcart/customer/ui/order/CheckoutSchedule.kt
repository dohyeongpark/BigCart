package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.DetailTopAppBar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/*
 * 주문서 시안 2026-12-21(03_일반_주문서): 달력에서 배송 날짜를 고른 뒤 2시간 단위 배송 시간대(14·16·18시)를 고른다.
 * TODO(명세 9장): 배송 가능한 날짜(시안: 토요일)·시간대·마감 기준은 임시값. 서버가 가능한 날짜·시간을 주면 그 값을 쓴다.
 * TODO(B-서버): 주문 API 에 배송 날짜·시간대 항목이 없어 아직 보내지 않는다.
 */

/** 배송 시간대 시작 시각들(2시간 단위). */
internal val CHECKOUT_SLOT_STARTS: List<LocalTime> = listOf(LocalTime.of(14, 0), LocalTime.of(16, 0), LocalTime.of(18, 0))
internal const val CHECKOUT_SLOT_HOURS = 2L

/** 배송 가능한 요일(시안 "토요일 배달"). */
internal val DELIVERY_WEEKDAYS: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY)

/** 2시간 배송 시간대. */
data class CheckoutSlot(val date: LocalDate, val start: LocalTime) {
    val end: LocalTime get() = start.plusHours(CHECKOUT_SLOT_HOURS)
    val label: String get() = "%02d:%02d–%02d:%02d".format(start.hour, start.minute, end.hour, end.minute)
    val startAt: LocalDateTime get() = date.atTime(start)
}

/** 준비 시간([PREPARE_HOURS]) 안에 시작하는 시간대는 마감. */
internal fun CheckoutSlot.isClosed(now: LocalDateTime): Boolean = startAt.isBefore(now.plusHours(PREPARE_HOURS))

internal fun checkoutSlots(date: LocalDate): List<CheckoutSlot> = CHECKOUT_SLOT_STARTS.map { CheckoutSlot(date, it) }

/** 그 날짜에 배송할 수 있나: 배송 요일이고, 마감되지 않은 시간대가 하나라도 있다. */
internal fun isDeliveryDate(date: LocalDate, now: LocalDateTime): Boolean =
    date.dayOfWeek in DELIVERY_WEEKDAYS && checkoutSlots(date).any { !it.isClosed(now) }

/** "12월 19일 (토)" */
internal fun checkoutDateLabel(date: LocalDate): String =
    "${date.monthValue}월 ${date.dayOfMonth}일 (${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)})"

/** "토요일" */
internal fun weekdayName(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)

/** 배송 날짜 칸("배송 날짜 선택 ›" 또는 "12월 19일 (토) · 변경 ›"). 흰 바탕 + 테두리. */
@Composable
internal fun CheckoutDateField(date: LocalDate?, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(BcRadius.button.dp))
            .border(1.dp, BcColor.Line, RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Background)
            .clickable(onClick = onClick).padding(horizontal = BcSpace.lg.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            if (date == null) "배송 날짜 선택 ›" else "${checkoutDateLabel(date)}  ·  변경 ›",
            style = BcType.label14, color = BcColor.Navy,
        )
    }
}

/**
 * 배송 시간대 한 칸. 날짜를 안 골랐으면 회색(비활성), 마감이면 "· 마감" 회색, 고르면 연파랑 + 파란 테두리 + ✓.
 */
@Composable
internal fun CheckoutSlotRow(label: String, enabled: Boolean, closed: Boolean, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.button.dp)
    val active = enabled && !closed
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(shape)
            .background(if (selected) BcColor.InfoSurface else if (active) BcColor.Background else BcColor.Surface)
            .then(
                if (selected) Modifier.border(1.dp, BcColor.Primary, shape)
                else if (active) Modifier.border(1.dp, BcColor.Line, shape) else Modifier,
            )
            .clickable(enabled = active, onClick = onClick).padding(horizontal = BcSpace.lg.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            when {
                selected -> "✓ $label"
                closed -> "$label · 마감"
                else -> label
            },
            style = BcType.label14,
            color = if (selected) BcColor.Primary else if (active) BcColor.Navy else BcColor.NeutralText,
        )
    }
}

/** 배송 날짜 선택(달력). 배송할 수 있는 날만 파랗게 표시하고 누를 수 있다. 시안 02_주문서_달력. */
@Composable
internal fun CheckoutCalendar(
    month: YearMonth,
    now: LocalDateTime,
    selected: LocalDate?,
    onBack: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("배송 날짜 선택", onBack)
        Column(
            Modifier.padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${month.year}년 ${month.monthValue}월", style = BcType.title18, color = BcColor.Text, modifier = Modifier.weight(1f))
                Text(DELIVERY_WEEKDAYS.joinToString { it.getDisplayName(TextStyle.FULL, Locale.KOREAN) } + " 배달", style = BcType.body14Regular, color = BcColor.Sub)
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("월", "화", "수", "목", "금", "토", "일").forEach {
                    Text(it, style = BcType.caption12, color = BcColor.Sub, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            val leading = month.atDay(1).dayOfWeek.value - 1
            val cells: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    (0 until 7).forEach { i ->
                        val date = week.getOrNull(i)
                        Box(Modifier.weight(1f)) {
                            if (date != null) CalendarDay(date.dayOfMonth, available = isDeliveryDate(date, now), selected = date == selected) { onSelect(date) }
                        }
                    }
                }
            }
            Text("파란색으로 표시된 날짜에 배달할 수 있어요.", style = BcType.body14Regular, color = BcColor.Sub)
        }
    }
}

/** 피그마 컴포넌트 CalendarDay: 회색 칸(배송 불가) / 연파랑 칸 + 파란 숫자(배송 가능) / 파란 칸(선택). */
@Composable
private fun CalendarDay(day: Int, available: Boolean, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(BcRadius.button.dp))
            .background(if (selected) BcColor.Primary else if (available) BcColor.InfoSurface else BcColor.Surface)
            .clickable(enabled = available, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.toString(), style = BcType.label14,
            color = if (selected) BcColor.OnPrimary else if (available) BcColor.Primary else BcColor.NeutralText,
        )
    }
}

@Composable
internal fun CheckoutSectionTitle(text: String) = Text(text, style = BcType.title20, color = BcColor.Navy)

@Composable
internal fun VGap(h: Int) = Spacer(Modifier.height(h.dp))

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun CheckoutCalendarPreview() = BigCartTheme {
    CheckoutCalendar(YearMonth.of(2026, 12), LocalDateTime.of(2026, 12, 17, 10, 0), null, {}, {})
}
