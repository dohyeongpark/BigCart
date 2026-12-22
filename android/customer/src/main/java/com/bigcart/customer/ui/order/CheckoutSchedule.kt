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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.IconBox
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/*
 * 주문서 시안 2026-12-21(03_일반_주문서): 달력에서 배송 날짜를 고른 뒤 2시간 단위 배송 시간대(14·16·18시)를 고른다.
 * TODO(명세 9장): 배송 가능한 날짜(오늘부터 2주 후까지, 2026-12-22 변경)·시간대·마감 기준은 임시값. TODO: 서버 GET /api/delivery-slots 값으로 바꾼다.
 * 고른 날짜와 시간대는 주문할 때 deliveryDate·slotId 로 보낸다. 서버도 같은 규칙(DeliverySchedule)으로 다시 확인한다.
 */

/** 배송 시간대 시작 시각들(2시간 단위). */
internal val CHECKOUT_SLOT_STARTS: List<LocalTime> = listOf(LocalTime.of(14, 0), LocalTime.of(16, 0), LocalTime.of(18, 0))
internal const val CHECKOUT_SLOT_HOURS = 2L

/** 배송 날짜는 오늘부터 이만큼 뒤(2주)까지 고를 수 있다. 요일 제한은 없다. */
internal const val DELIVERY_RANGE_DAYS = 14L

/** 2시간 배송 시간대. */
data class CheckoutSlot(val date: LocalDate, val start: LocalTime) {
    val end: LocalTime get() = start.plusHours(CHECKOUT_SLOT_HOURS)
    val label: String get() = "%02d:%02d–%02d:%02d".format(start.hour, start.minute, end.hour, end.minute)
    val startAt: LocalDateTime get() = date.atTime(start)

    /** 서버 DeliverySlot 의 id. 예: 14-16 */
    val id: String get() = "%02d-%02d".format(Locale.ROOT, start.hour, end.hour)
}

/** 주문한 시각부터 이만큼 지난 뒤에 시작하는 시간대만 고를 수 있다(2026-12-22 결정). 서버 DeliveryWindow.PREPARE_TIME 과 같다. */
internal const val ORDER_LEAD_HOURS = 3L

/** 시작까지 [ORDER_LEAD_HOURS] 보다 적게 남은 시간대는 마감. 정확히 3시간 남았으면 고를 수 있다. */
internal fun CheckoutSlot.isClosed(now: LocalDateTime): Boolean = startAt.isBefore(now.plusHours(ORDER_LEAD_HOURS))

internal fun checkoutSlots(date: LocalDate): List<CheckoutSlot> = CHECKOUT_SLOT_STARTS.map { CheckoutSlot(date, it) }

/** 고를 수 있는 배송 날짜: 오늘부터 2주 후까지. 오늘은 마감되지 않은 시간대가 남아 있을 때만 넣는다. */
internal fun deliveryDates(now: LocalDateTime): List<LocalDate> =
    (0..DELIVERY_RANGE_DAYS).map { now.toLocalDate().plusDays(it) }.filter { date -> checkoutSlots(date).any { !it.isClosed(now) } }

/** 오늘 시간대가 모두 마감됐을 때 달력에 보여 주는 안내. */
internal const val TODAY_CLOSED = "오늘 배송은 마감됐어요. 내일부터 고를 수 있어요."

/** 달력 줄(월~일). 그 달 1일부터 말일까지 모두 넣고, 앞뒤 달 자리는 null(빈칸)이다. */
internal fun calendarWeeks(month: YearMonth): List<List<LocalDate?>> {
    val leading = month.atDay(1).dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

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

/**
 * 배송 날짜 선택(달력). 한 달 전체를 보여 주고, 고를 수 있는 날([deliveryDates])만 파란 칸으로 표시한다.
 * 고를 수 있는 날이 있는 달 사이만 화살표로 넘긴다.
 */
@Composable
internal fun CheckoutCalendar(
    now: LocalDateTime,
    selected: LocalDate?,
    onBack: () -> Unit,
    onSelect: (LocalDate) -> Unit,
    initialMonth: YearMonth? = null,
) {
    val dates = deliveryDates(now)
    val firstMonth = YearMonth.from(dates.first())
    val lastMonth = YearMonth.from(dates.last())
    var shownMonth by rememberSaveable { mutableStateOf(initialMonth ?: selected?.let(YearMonth::from) ?: firstMonth) }
    val month = shownMonth.coerceIn(firstMonth, lastMonth)
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("배송 날짜 선택", onBack)
        Column(
            Modifier.padding(horizontal = BcSpace.lg.dp + BcSpace.sm.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MonthArrow(BcIcons.previous, "이전 달", visible = month > firstMonth) { shownMonth = month.minusMonths(1) }
                Text(
                    "${month.year}년 ${month.monthValue}월", style = BcType.title18, color = BcColor.Text,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                MonthArrow(BcIcons.next, "다음 달", visible = month < lastMonth) { shownMonth = month.plusMonths(1) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                listOf("월", "화", "수", "목", "금", "토", "일").forEach {
                    Text(it, style = BcType.caption12, color = BcColor.Sub, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            calendarWeeks(month).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f)) {
                            if (date != null) CalendarDay(date.dayOfMonth, available = date in dates, selected = date == selected) { onSelect(date) }
                        }
                    }
                }
            }
            if (dates.first() > now.toLocalDate()) Text(TODAY_CLOSED, style = BcType.body14Medium, color = BcColor.Text)
            Text("파란 칸의 날짜를 고를 수 있어요. ${checkoutDateLabel(dates.last())}까지예요.", style = BcType.body14Regular, color = BcColor.Sub)
        }
    }
}

/** 달 넘기기 화살표. 더 넘길 달이 없으면 자리만 남긴다. */
@Composable
private fun MonthArrow(icon: ImageVector, description: String, visible: Boolean, onClick: () -> Unit) {
    if (visible) IconBox(icon, description, onClick) else Spacer(Modifier.size(48.dp))
}

/** 달력 날짜 칸: 연파랑 칸 + 파란 숫자(배송 가능) / 파란 칸(선택) / 칸 없이 숫자만(고를 수 없음, 회색을 쓰지 않는다). */
@Composable
private fun CalendarDay(day: Int, available: Boolean, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(BcRadius.button.dp))
            .background(if (selected) BcColor.Primary else if (available) BcColor.InfoSurface else BcColor.Background)
            .clickable(enabled = available, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.toString(), style = if (available) BcType.label14 else BcType.body14Regular,
            color = if (selected) BcColor.OnPrimary else if (available) BcColor.Primary else BcColor.Text,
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
    CheckoutCalendar(LocalDateTime.of(2026, 12, 22, 10, 0), null, {}, {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "다음 달")
@Composable
private fun CheckoutCalendarNextMonthPreview() = BigCartTheme {
    CheckoutCalendar(LocalDateTime.of(2026, 12, 22, 10, 0), LocalDate.of(2027, 1, 2), {}, {})
}
