package com.bigcart.customer

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.customer.ui.order.DeliverySlot
import com.bigcart.customer.ui.order.DeliveryTimeSheet
import com.bigcart.customer.ui.order.deliveryDays
import com.bigcart.customer.ui.order.isSelectable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

/** 배달 받을 시간: 30분 구간 만들기와 시간 선택 시트. */
class DeliveryTimeTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)

    @Test fun `구간은 모두 30분이고 이어진다`() {
        val tomorrow = deliveryDays(at(21, 13)).last().slots
        assertEquals(at(22, 10), tomorrow.first().start)
        assertEquals(at(22, 22), tomorrow.last().end)
        assertEquals(24, tomorrow.size)
        tomorrow.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.start) }
    }

    @Test fun `오늘은 준비 시간 이후 첫 구간부터 고를 수 있다`() {
        assertEquals(at(21, 15, 30), deliveryDays(at(21, 13, 10)).first().slots.first().start)
        assertEquals(at(21, 15), deliveryDays(at(21, 13)).first().slots.first().start)
    }

    @Test fun `오늘 남은 구간이 없으면 내일만 보여 준다`() {
        val days = deliveryDays(at(21, 19, 31))
        assertEquals(listOf("내일 12/22"), days.map { it.label })
    }

    @Test fun `연말에는 다음 해 날짜로 넘어간다`() {
        assertEquals("내일 1/1", deliveryDays(at(31, 13)).last().label)
    }

    @Test fun `시간이 지나면 고른 구간을 쓸 수 없다`() {
        val slot = DeliverySlot(at(21, 15))
        assertTrue(slot.isSelectable(at(21, 13)))
        assertFalse(slot.isSelectable(at(21, 13, 1)))
    }

    @Test fun sheet() {
        val days = deliveryDays(at(21, 13, 10))
        paparazzi.snapshot("delivery_time_sheet") {
            BigCartTheme { DeliveryTimeSheet(days, days.first().slots[1], {}, {}) }
        }
    }
}
