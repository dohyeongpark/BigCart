package com.bigcart.customer.ui.order

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 배달 받을 시간 한 칸의 길이(분). */
internal const val SLOT_MINUTES = 30L

// TODO(명세 9장): 배달 가능 시간대·준비 시간·예약 가능 날짜는 아직 정해지지 않은 임시값이다. 서버가 가능한 시간을 주면 그 값을 쓴다.
internal val DELIVERY_OPEN: LocalTime = LocalTime.of(10, 0)
internal val DELIVERY_CLOSE: LocalTime = LocalTime.of(22, 0)
internal const val PREPARE_HOURS = 2L
internal const val BOOKABLE_DAYS = 2L

/** 배달 받을 30분 구간. [start] 부터 30분 동안이다. */
data class DeliverySlot(val start: LocalDateTime) {
    val end: LocalDateTime get() = start.plusMinutes(SLOT_MINUTES)

    fun timeRange(): String = "${start.format(HH_MM)} ~ ${end.format(HH_MM)}"
}

/** 고를 수 있는 하루와 그날의 30분 구간들. */
data class DeliveryDay(val date: LocalDate, val label: String, val slots: List<DeliverySlot>)

private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** [now] 기준으로 고를 수 있는 날짜와 구간. 남은 구간이 없는 날은 뺀다. */
internal fun deliveryDays(now: LocalDateTime): List<DeliveryDay> =
    (0 until BOOKABLE_DAYS).mapNotNull { offset ->
        val date = now.toLocalDate().plusDays(offset)
        val close = date.atTime(DELIVERY_CLOSE)
        val slots = generateSequence(DeliverySlot(date.atTime(DELIVERY_OPEN))) { DeliverySlot(it.end) }
            .takeWhile { !it.end.isAfter(close) }
            .filter { it.isSelectable(now) }
            .toList()
        if (slots.isEmpty()) null else DeliveryDay(date, dayLabel(date, now.toLocalDate()), slots)
    }

/** 화면을 오래 열어 두면 골라 둔 시간이 지날 수 있어 주문 직전에도 확인한다. */
internal fun DeliverySlot.isSelectable(now: LocalDateTime): Boolean = !start.isBefore(now.plusHours(PREPARE_HOURS))

internal fun dayLabel(date: LocalDate, today: LocalDate): String {
    val md = "${date.monthValue}/${date.dayOfMonth}"
    return when (date) {
        today -> "오늘 $md"
        today.plusDays(1) -> "내일 $md"
        else -> md
    }
}

/** 주문서의 "배달 받을 시간" 카드. [slot] 이 null 이면 가능한 빨리. */
@Composable
internal fun DeliveryTimeCard(slot: DeliverySlot?, onClick: () -> Unit) {
    BcCard {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                Text("배달 받을 시간", style = BcType.body15Medium, color = BcColor.Text)
                Text(
                    slot?.let { "${it.start.monthValue}/${it.start.dayOfMonth} ${it.timeRange()}" } ?: "가능한 빨리",
                    style = BcType.body14Regular, color = BcColor.Text,
                )
            }
            Text("변경", style = BcType.body14Medium, color = BcColor.Primary)
        }
    }
}

/** 날짜와 30분 구간을 고르는 시트. "이 시간으로 받기"를 눌러야 반영된다. */
@Composable
internal fun DeliveryTimeSheet(
    days: List<DeliveryDay>,
    selected: DeliverySlot?,
    onConfirm: (DeliverySlot?) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(selected?.takeIf { s -> days.any { s in it.slots } }) }
    var day by remember { mutableStateOf(days.firstOrNull { draft in it.slots } ?: days.firstOrNull()) }

    BcBottomSheet(onDismiss) {
        Text("배달 받을 시간", style = BcType.title18, color = BcColor.Text)
        Text("30분 단위로 고를 수 있어요", style = BcType.caption12, color = BcColor.Sub)
        BcChip("가능한 빨리", selected = draft == null, onClick = { draft = null })
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            days.forEach { d -> BcChip(d.label, selected = d == day, onClick = { day = d }) }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            day?.slots.orEmpty().chunked(SLOT_COLUMNS).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    row.forEach { s ->
                        BcChip(s.timeRange(), selected = s == draft, onClick = { draft = s }, modifier = Modifier.weight(1f))
                    }
                    repeat(SLOT_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        BcButton(
            if (draft == null) "가능한 빨리 받기" else "이 시간으로 받기",
            { onConfirm(draft) }, Modifier.fillMaxWidth(),
        )
    }
}

private const val SLOT_COLUMNS = 2

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun DeliveryTimeSheetPreview() {
    val days = deliveryDays(LocalDateTime.of(2026, 12, 21, 13, 10))
    DeliveryTimeSheet(days, days.first().slots[1], {}, {})
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DeliveryTimeCardPreview() = DeliveryTimeCard(null) {}
