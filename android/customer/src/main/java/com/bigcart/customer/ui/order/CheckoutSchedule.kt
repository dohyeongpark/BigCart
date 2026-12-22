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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
 * 주문서 시안 2026-12-21(03_일반_주문서): 달력에서 배송 날짜를 고른 뒤 팝업에서 희망 배송 시간(2026-12-22 변경)을 고른다.
 * TODO(명세 9장): 배송 가능한 날짜(오늘부터 2주 후까지)와 시간은 앱에도 적어 둔 값이다. TODO: 서버 GET /api/delivery-slots 값으로 바꾼다.
 * 고른 날짜와 시간은 주문할 때 deliveryDate·deliveryTime 으로 그대로 보낸다. 서버도 같은 규칙(DeliverySchedule)으로 다시 확인한다.
 */

/** 고를 수 있는 배송 시간: 오전 11시부터 오후 8시까지 1시간 단위. 서버 DeliverySchedule 과 같다. */
internal val DELIVERY_HOURS = 11..20

/** 배송 날짜는 오늘부터 이만큼 뒤(2주)까지 고를 수 있다. 요일 제한은 없다. */
internal const val DELIVERY_RANGE_DAYS = 14L

/** 주문한 시각부터 이만큼 지난 뒤의 시간만 고를 수 있다(2026-12-22 결정). 서버 DeliverySchedule.PREPARE_TIME 과 같다. */
internal const val ORDER_LEAD_HOURS = 3L

/** 배송까지 [ORDER_LEAD_HOURS] 보다 적게 남았는지. 정확히 3시간 남았으면 고를 수 있다. */
internal fun isTooSoon(date: LocalDate, time: LocalTime, now: LocalDateTime): Boolean = date.atTime(time).isBefore(now.plusHours(ORDER_LEAD_HOURS))

/** 그날 고를 수 있는 배송 시간. 너무 이른 시간은 뺀다. */
internal fun deliveryTimes(date: LocalDate, now: LocalDateTime): List<LocalTime> =
    DELIVERY_HOURS.map { LocalTime.of(it, 0) }.filterNot { isTooSoon(date, it, now) }

/** 고를 수 있는 배송 날짜: 오늘부터 2주 후까지. 오늘은 고를 시간이 남아 있을 때만 넣는다. */
internal fun deliveryDates(now: LocalDateTime): List<LocalDate> =
    (0..DELIVERY_RANGE_DAYS).map { now.toLocalDate().plusDays(it) }.filter { deliveryTimes(it, now).isNotEmpty() }

/** 오늘 고를 수 있는 시간이 없을 때 달력에 보여 주는 안내. */
internal const val TODAY_UNAVAILABLE = "배송은 내일부터 고를 수 있어요."

/** "오후 2:00" */
internal fun deliveryTimeLabel(time: LocalTime): String = LocalDate.MIN.atTime(time).koreanClock()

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

/** 주문서에서 배송 날짜·시간을 고르는 한 줄. 고른 값이 있으면 "[value] · 변경 ›", 없으면 "[placeholder] ›". */
@Composable
internal fun CheckoutPickField(value: String?, placeholder: String, onClick: () -> Unit, enabled: Boolean = true) {
    val shape = RoundedCornerShape(BcRadius.button.dp)
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(shape)
            .then(if (enabled) Modifier.border(1.dp, BcColor.Line, shape) else Modifier)
            .background(if (enabled) BcColor.Background else BcColor.Surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = BcSpace.lg.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            if (value == null) "$placeholder ›" else "$value  ·  변경 ›",
            style = BcType.label14, color = if (enabled) BcColor.Navy else BcColor.NeutralText,
        )
    }
}

/** 배송 시간 팝업. 시간을 누르면 바로 정해지고 닫힌다. */
@Composable
internal fun DeliveryTimeDialog(times: List<LocalTime>, selected: LocalTime?, onDismiss: () -> Unit, onSelect: (LocalTime) -> Unit) =
    Dialog(onDismissRequest = onDismiss) { DeliveryTimeList(times, selected, onSelect) }

/** 팝업 안의 시간 목록. 고를 수 있는 시간만 한 줄에 하나씩 보여 주고, 화면이 작으면 목록만 스크롤한다. */
@Composable
internal fun DeliveryTimeList(times: List<LocalTime>, selected: LocalTime?, onSelect: (LocalTime) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Background).padding(vertical = BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Text("배송 시간 선택", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.padding(horizontal = BcSpace.lg.dp))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            times.forEach { time ->
                val picked = time == selected
                Row(
                    Modifier.fillMaxWidth().height(48.dp).background(if (picked) BcColor.InfoSurface else BcColor.Background)
                        .selectable(selected = picked, role = Role.RadioButton) { onSelect(time) }.padding(horizontal = BcSpace.lg.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        deliveryTimeLabel(time), style = BcType.label14,
                        color = if (picked) BcColor.Primary else BcColor.Navy, modifier = Modifier.weight(1f),
                    )
                    if (picked) Icon(BcIcons.check, null, tint = BcColor.Primary)
                }
            }
        }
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
            if (dates.first() > now.toLocalDate()) Text(TODAY_UNAVAILABLE, style = BcType.body14Medium, color = BcColor.Text)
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

@Preview(showBackground = true, widthDp = 360, name = "배송 시간 팝업")
@Composable
private fun DeliveryTimeListPreview() = BigCartTheme {
    val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    DeliveryTimeList(deliveryTimes(now.toLocalDate(), now), LocalTime.of(15, 0)) {}
}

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
