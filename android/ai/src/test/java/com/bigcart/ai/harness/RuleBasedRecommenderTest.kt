package com.bigcart.ai.harness

import com.bigcart.ai.harness.RuleBasedRecommender.SlotPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedRecommenderTest {
    private val byId = TestCatalog.byId
    private fun pool(label: String, vararg ids: Long) = SlotPool(Slot(label, SlotOrigin.EXPANDED), ids.map { byId.getValue(it) })
    private val pools = listOf(pool("고기", 3, 2), pool("아침", 6, 5, 10), pool("음료", 1))

    @Test fun `슬롯을 돌아가며 하나씩`() {
        val r = RuleBasedRecommender.pick(pools, budget = null, limit = 5, catalog = byId) { it.label }
        assertEquals(listOf(3L, 6L, 1L, 2L, 5L), r.map { it.productId })
        assertEquals(listOf("고기", "아침", "음료", "고기", "아침"), r.map { it.reason })
    }

    @Test fun `예산을 넘는 상품은 건너뛴다`() {
        val r = RuleBasedRecommender.pick(pools, budget = 50_000, limit = 15, catalog = byId) { it.label }
        // 삼겹살 32,900 + 계란 8,490 + 생수 9,990 = 51,380 → 생수 건너뜀, 한우(89,000) 건너뜀, 바나나 5,990 …
        assertTrue(r.sumOf { byId.getValue(it.productId).price } <= 50_000)
        assertTrue(r.none { it.productId == 2L })
    }

    @Test fun `이미 고른 것에 이어서 채운다`() {
        val first = RuleBasedRecommender.pick(pools, null, 2, catalog = byId) { it.label }
        val more = RuleBasedRecommender.pick(pools, null, 4, first, byId) { it.label }
        assertEquals(2, more.size)
        assertTrue(more.none { m -> first.any { it.productId == m.productId } })
    }

    @Test fun `빈 슬롯뿐이면 아무것도 고르지 않는다`() =
        assertTrue(RuleBasedRecommender.pick(emptyList(), null, 5, catalog = byId) { it.label }.isEmpty())
}
