package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** 배달 현황 막대: 쇼퍼 아이콘을 서버가 준 위치에 놓되 내 아이콘은 덮지 않고, 안내 한 줄에는 다른 고객을 밝히지 않는다. */
class DeliveryMarkersTest {
    private val gap = 0.08f
    private val delta = 0.0001f

    // ---------------- 쇼퍼 아이콘의 위치 ----------------

    @Test fun `쇼퍼는 서버가 준 위치에 놓인다`() {
        assertEquals(0.45f, shopperMarkerAt(0.45f, gap), delta)
    }

    @Test fun `출발 직후에는 왼쪽 끝에 있다`() {
        assertEquals(0f, shopperMarkerAt(0f, gap), delta)
    }

    @Test fun `다 와도 쇼퍼 아이콘이 내 아이콘을 덮지 않게 간격만큼 앞에서 멈춘다`() {
        assertEquals(0.92f, shopperMarkerAt(0.99f, gap), delta)
        assertEquals(0.92f, shopperMarkerAt(1f, gap), delta)
    }

    @Test fun `멈추는 곳 앞까지는 그대로 따라간다`() {
        assertEquals(0.91f, shopperMarkerAt(0.91f, gap), delta)
        assertEquals(0.92f, shopperMarkerAt(0.92f, gap), delta)
    }

    @Test fun `범위를 벗어난 값이 와도 막대 밖으로 나가지 않는다`() {
        assertEquals(0f, shopperMarkerAt(-0.3f, gap), delta)
        assertEquals(0.92f, shopperMarkerAt(1.7f, gap), delta)
    }

    @Test fun `막대가 아이콘 간격보다 짧으면 왼쪽 끝에 둔다`() {
        assertEquals(0f, shopperMarkerAt(0.5f, 1.4f), delta)
    }

    @Test fun `간격이 없으면 끝까지 간다`() {
        assertEquals(1f, shopperMarkerAt(1f, 0f), delta)
        assertEquals(1f, shopperMarkerAt(1f, -0.2f), delta)
    }

    // ---------------- 안내 한 줄 ----------------

    @Test fun `먼저 들를 곳이 없으면 문 앞으로 오고 있다고 알린다`() {
        assertEquals("쇼퍼가 문 앞으로 오고 있어요.", deliveryCaption(0))
    }

    @Test fun `먼저 들를 곳이 있으면 몇 곳인지만 알리고 누구인지는 밝히지 않는다`() {
        assertEquals("다른 배송지 1곳을 먼저 들른 뒤 와요.", deliveryCaption(1))
        assertEquals("다른 배송지 3곳을 먼저 들른 뒤 와요.", deliveryCaption(3))
    }

    @Test fun `음수가 와도 먼저 들를 곳이 없는 것으로 본다`() {
        assertEquals("쇼퍼가 문 앞으로 오고 있어요.", deliveryCaption(-1))
    }
}
