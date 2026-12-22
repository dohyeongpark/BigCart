package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeliveryLabelTest {
    @Test fun `날짜와 시간을 한 줄로 보여 준다`() {
        assertEquals("희망 배송 · 12월 26일 (토) 오후 2:00", deliveryLabel("2026-12-26", "14:00"))
        assertEquals("희망 배송 · 12월 26일 (토) 오전 11:00", deliveryLabel("2026-12-26", "11:00"))
        assertEquals("희망 배송 · 12월 26일 (토) 오후 12:00", deliveryLabel("2026-12-26", "12:00"))
    }

    @Test fun `시간이 없으면 날짜만 보여 준다`() = assertEquals("배송일 · 12월 26일 (토)", deliveryLabel("2026-12-26", null))

    @Test fun `날짜가 없거나 읽을 수 없으면 그리지 않는다`() {
        assertNull(deliveryLabel(null, null))
        assertNull(deliveryLabel(null, "14:00"))
        assertNull(deliveryLabel("내일", "14:00"))
        assertEquals("배송일 · 12월 26일 (토)", deliveryLabel("2026-12-26", "14-16"))
    }
}
