package com.bigcart.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.customer.ui.order.CheckoutCalendar
import com.bigcart.customer.ui.order.CheckoutContent
import com.bigcart.customer.ui.order.CheckoutUiState
import com.bigcart.customer.ui.order.DeliveryTimeList
import com.bigcart.customer.ui.order.calendarWeeks
import com.bigcart.customer.ui.order.deliveryDates
import com.bigcart.customer.ui.order.deliveryTimeLabel
import com.bigcart.customer.ui.order.deliveryTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** 일반 구매 배송 날짜 달력: 오늘부터 2주 후까지, 다음 달로 넘기기. */
class CheckoutCalendarTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)

    @Test fun `오늘부터 2주 후까지 요일과 상관없이 모두 고를 수 있다`() {
        val dates = deliveryDates(now)
        assertEquals(LocalDate.of(2026, 12, 22), dates.first())
        assertEquals(LocalDate.of(2027, 1, 5), dates.last())
        assertEquals(15, dates.size)
    }

    @Test fun `오늘 고를 시간이 없으면 내일부터 고른다`() {
        assertEquals(LocalDate.of(2026, 12, 22), deliveryDates(now.withHour(17)).first())
        val late = deliveryDates(now.withHour(17).withMinute(1))
        assertEquals(LocalDate.of(2026, 12, 23), late.first())
        assertEquals(LocalDate.of(2027, 1, 5), late.last())
    }

    @Test fun `내일은 오전 11시부터 오후 8시까지 1시간 단위로 고른다`() {
        val tomorrow = deliveryTimes(now.toLocalDate().plusDays(1), now.withHour(20))
        assertEquals((11..20).map { LocalTime.of(it, 0) }, tomorrow)
        assertEquals("오전 11:00", deliveryTimeLabel(tomorrow.first()))
        assertEquals("오후 12:00", deliveryTimeLabel(tomorrow[1]))
        assertEquals("오후 8:00", deliveryTimeLabel(tomorrow.last()))
    }

    @Test fun `오늘은 주문 시각에서 3시간 뒤부터만 고른다`() {
        fun openAt(hour: Int, minute: Int) = deliveryTimes(now.toLocalDate(), now.withHour(hour).withMinute(minute)).map { it.hour }
        assertEquals((11..20).toList(), openAt(8, 0))
        assertEquals((12..20).toList(), openAt(8, 1))
        assertEquals(listOf(19, 20), openAt(16, 0))
        assertEquals(listOf(20), openAt(17, 0))
        assertEquals(emptyList<Int>(), openAt(17, 1))
    }

    @Test fun `달력에는 한 달 전체가 나오고 앞뒤 달 날짜는 없다`() {
        listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1), YearMonth.of(2027, 2)).forEach { month ->
            val weeks = calendarWeeks(month)
            assertEquals((1..month.lengthOfMonth()).map { month.atDay(it) }, weeks.flatten().filterNotNull())
            assertTrue(weeks.all { it.size == 7 })
            weeks.forEach { week -> week.forEachIndexed { i, date -> if (date != null) assertEquals(i + 1, date.dayOfWeek.value) } }
        }
    }

    @Test fun calendar_this_month() = paparazzi.snapshot("calendar_this_month") {
        BigCartTheme { CheckoutCalendar(now, LocalDate.of(2026, 12, 24), {}, {}) }
    }

    @Test fun calendar_today_closed() = paparazzi.snapshot("calendar_today_closed") {
        BigCartTheme { CheckoutCalendar(now.withHour(19), null, {}, {}) }
    }

    @Test fun delivery_time_popup() = paparazzi.snapshot("delivery_time_popup") {
        BigCartTheme {
            Box(Modifier.fillMaxSize().background(BcColor.Scrim).padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
                DeliveryTimeList(deliveryTimes(now.toLocalDate(), now), LocalTime.of(15, 0)) {}
            }
        }
    }

    @Test fun delivery_time_picked() = paparazzi.snapshot("delivery_time_picked") {
        BigCartTheme {
            CheckoutContent(CheckoutUiState(deliveryDate = now.toLocalDate(), deliveryTime = LocalTime.of(15, 0)), {}, {}, {}, {}, now = now)
        }
    }

    @Test fun calendar_next_month() = paparazzi.snapshot("calendar_next_month") {
        BigCartTheme { CheckoutCalendar(now, null, {}, {}, initialMonth = YearMonth.of(2027, 1)) }
    }
}
