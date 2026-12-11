package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedRecommenderTest {
    private val retriever = ProductRetriever(TestCatalog.items)

    @Test fun `검색 결과를 인기순으로 예산까지 담는다`() {
        val result = RuleBasedRecommender.recommend("캠핑 고기", Constraints(budget = 50_000), retriever, TestCatalog.byId)
        // 캠핑/고기 매칭: 삼겹살(90) 32,900 → 숯(40) 12,900 = 45,800. 한우는 예산 초과로 검색에서 제외.
        assertEquals(listOf(3L, 9L), result.map { it.productId })
        assertTrue(result.sumOf { it.unitPrice * it.quantity } <= 50_000)
        assertTrue(result.all { it.reason == RuleBasedRecommender.REASON })
    }

    @Test fun `검색 결과가 없으면 전체 인기 상품에서 고른다`() {
        val result = RuleBasedRecommender.recommend("뭐든", Constraints(budget = 20_000), retriever, TestCatalog.byId)
        assertTrue(result.isNotEmpty())
        assertEquals(4L, result.first().productId) // 인기 99
        assertTrue(result.sumOf { it.unitPrice } <= 20_000)
    }

    @Test fun `예산 없으면 최대 개수까지`() {
        val result = RuleBasedRecommender.recommend("아침", Constraints(), retriever, TestCatalog.byId, maxItems = 2)
        assertEquals(2, result.size)
    }
}
