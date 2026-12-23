package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 배달 현황 막대: 서버가 준 위치(%)를 아이콘 위치로 옮기되, 아이콘끼리 가려지지 않게 벌린다. */
class DeliveryMarkersTest {
    private val gap = 0.08f
    private val delta = 0.0001f

    private fun stop(percent: Int, delivered: Boolean = false, name: String = "고객") = DeliveryStop(name, null, percent, delivered)
    private fun markers(shopper: Int, vararg stops: DeliveryStop) = deliveryMarkers(shopper, stops.toList(), gap)
    private fun assertPositions(expected: List<Float>, actual: List<Float>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertEquals(e, a, delta) }
    }

    // ---------------- 일반 주문(먼저 받는 고객 없음) ----------------

    @Test fun `쇼퍼는 서버가 준 위치에 놓인다`() {
        val m = markers(45)
        assertEquals(0.45f, m.progress, delta)
        assertEquals(0.45f, m.shopper, delta)
        assertTrue(m.stops.isEmpty())
    }

    @Test fun `출발 직후에는 왼쪽 끝에 있다`() {
        assertEquals(0f, markers(0).shopper, delta)
    }

    @Test fun `다 와도 쇼퍼 아이콘이 내 아이콘을 덮지 않고 막대만 끝까지 찬다`() {
        val m = markers(99)
        assertEquals(0.99f, m.progress, delta)
        assertEquals(1f - gap, m.shopper, delta)
    }

    @Test fun `범위를 벗어난 값은 0과 100으로 본다`() {
        assertEquals(0f, markers(-5).progress, delta)
        assertEquals(1f, markers(120).progress, delta)
        assertPositions(listOf(gap, 1f - gap), markers(50, stop(-20), stop(300)).stops)
    }

    // ---------------- 소분 구매(먼저 받는 고객) ----------------

    @Test fun `멀리 떨어진 고객은 서버가 준 위치 그대로다`() {
        val m = markers(40, stop(25, delivered = true), stop(60))
        assertPositions(listOf(0.25f, 0.60f), m.stops)
        assertEquals(0.40f, m.shopper, delta)
    }

    @Test fun `다음에 들를 고객에게 다 와도 그 아이콘을 덮지 않는다`() {
        val m = markers(25, stop(25), stop(60))
        assertEquals(0.25f, m.progress, delta)
        assertEquals(0.25f - gap, m.shopper, delta)
    }

    @Test fun `배달을 마친 고객은 지나갈 수 있고 그다음 고객 앞에서 멈춘다`() {
        val delivered = markers(25, stop(25, delivered = true), stop(60))
        assertEquals(0.25f, delivered.shopper, delta)
        assertEquals(0.60f - gap, markers(60, stop(25, delivered = true), stop(60)).shopper, delta)
        // 앞 배송지를 모두 마치면 나에게만 막힌다.
        assertEquals(1f - gap, markers(99, stop(25, delivered = true), stop(60, delivered = true)).shopper, delta)
    }

    @Test fun `가까이 사는 이웃은 아이콘이 포개지지 않게 벌린다`() {
        val m = markers(50, stop(93), stop(96))
        assertPositions(listOf(1f - gap * 2, 1f - gap), m.stops)
        // 쇼퍼도 같은 눈금으로 옮긴다: 첫 이웃(93%)까지의 절반쯤 왔다.
        assertEquals((1f - gap * 2) * 50 / 93, m.shopper, delta)
    }

    @Test fun `벌려 놓은 뒤에도 쇼퍼는 아직 안 들른 고객을 지나치지 않는다`() {
        val stops = arrayOf(stop(93), stop(96))
        for (percent in 0..93) {
            val m = markers(percent, *stops)
            assertTrue("$percent%", m.shopper <= m.stops[0] - gap + delta)
        }
        // 첫 이웃에게 도착하면 막대는 그 아이콘까지 찬다.
        assertEquals(1f - gap * 2, markers(93, *stops).progress, delta)
    }

    @Test fun `매장 바로 옆에 사는 고객 앞에도 쇼퍼가 설 자리를 둔다`() {
        val m = markers(0, stop(1), stop(2))
        assertPositions(listOf(gap, gap * 2), m.stops)
        assertEquals(0f, m.shopper, delta)
    }

    @Test fun `고객이 많으면 간격을 줄여서 모두 막대 안에 순서대로 놓는다`() {
        val stops = Array(20) { stop(50) }
        val m = markers(10, *stops)
        val all = m.stops + 1f
        assertEquals(20, m.stops.size)
        assertTrue(m.stops.all { it > 0f && it < 1f })
        all.zipWithNext().forEach { (a, b) -> assertEquals(1f / 21, b - a, delta) }
        assertTrue(m.shopper in 0f..m.stops[0])
    }

    @Test fun `쇼퍼가 나아가면 막대도 뒤로 가지 않는다`() {
        val layouts = listOf(
            emptyArray(),
            arrayOf(stop(25), stop(60)),
            arrayOf(stop(93), stop(96)),
            arrayOf(stop(1), stop(2), stop(99)),
            arrayOf(stop(50), stop(50), stop(50)),
        )
        for (stops in layouts) {
            val progress = (0..100).map { markers(it, *stops).progress }
            assertEquals(0f, progress.first(), delta)
            assertEquals(1f, progress.last(), delta)
            progress.zipWithNext().forEach { (a, b) -> assertTrue("${stops.map { it.positionPercent }}: $a → $b", b >= a - delta) }
        }
    }

    @Test fun `고객 아이콘은 받은 순서를 지키고 서로 간격 이상 떨어진다`() {
        val layouts = listOf(
            arrayOf(stop(10), stop(11), stop(12), stop(13)),
            arrayOf(stop(99), stop(99)),
            arrayOf(stop(1), stop(50), stop(99)),
            arrayOf(stop(30), stop(31), stop(90), stop(91)),
        )
        for (stops in layouts) {
            val all = listOf(0f) + markers(0, *stops).stops + 1f
            all.zipWithNext().forEach { (a, b) -> assertTrue("${stops.map { it.positionPercent }}: $all", b - a >= gap - delta) }
        }
    }

    // ---------------- 안내 문구 ----------------

    @Test fun `안내 문구는 먼저 받는 고객의 배달 여부를 그대로 옮긴다`() {
        assertEquals("쇼퍼가 문 앞으로 오고 있어요.", deliveryCaption(emptyList()))
        assertEquals("장보기왕님에게 먼저 들른 뒤 와요.", deliveryCaption(listOf(stop(20, delivered = true, name = "정○○"), stop(50, name = "장보기왕"))))
        assertEquals(
            "정○○님 외 2명에게 먼저 들른 뒤 와요.",
            deliveryCaption(listOf(stop(20, name = "정○○"), stop(50, name = "장보기왕"), stop(70, name = "라면좋아"))),
        )
        assertEquals("앞 배송지를 모두 마치고 문 앞으로 오고 있어요.", deliveryCaption(listOf(stop(20, delivered = true), stop(50, delivered = true))))
    }
}
