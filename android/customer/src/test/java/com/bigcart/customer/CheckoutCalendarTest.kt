package com.bigcart.customer

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.customer.ui.order.CheckoutCalendar
import com.bigcart.customer.ui.order.calendarWeeks
import com.bigcart.customer.ui.order.checkoutSlots
import com.bigcart.customer.ui.order.deliveryDates
import com.bigcart.customer.ui.order.isClosed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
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

    @Test fun `오늘 시간대가 모두 마감이면 내일부터 고른다`() {
        assertEquals(LocalDate.of(2026, 12, 22), deliveryDates(now.withHour(15)).first())
        val late = deliveryDates(now.withHour(15).withMinute(1))
        assertEquals(LocalDate.of(2026, 12, 23), late.first())
        assertEquals(LocalDate.of(2027, 1, 5), late.last())
    }

    @Test fun `주문 시각부터 3시간 뒤에 시작하는 시간대만 고른다`() {
        val today = checkoutSlots(now.toLocalDate())
        fun openAt(hour: Int, minute: Int) = today.filter { !it.isClosed(now.withHour(hour).withMinute(minute)) }.map { it.id }
        assertEquals(listOf("14-16", "16-18", "18-20"), openAt(11, 0))
        assertEquals(listOf("16-18", "18-20"), openAt(11, 1))
        assertEquals(listOf("18-20"), openAt(13, 1))
        assertEquals(listOf("18-20"), openAt(15, 0))
        assertEquals(emptyList<String>(), openAt(15, 1))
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
        BigCartTheme { CheckoutCalendar(now.withHour(16), null, {}, {}) }
    }

    @Test fun calendar_next_month() = paparazzi.snapshot("calendar_next_month") {
        BigCartTheme { CheckoutCalendar(now, null, {}, {}, initialMonth = YearMonth.of(2027, 1)) }
    }
}
