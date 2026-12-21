package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductRetrieverTest {
    private val r = ProductRetriever(ServerCatalog.items)

    @Test fun `동의어 - 달걀로 계란을 찾는다`() =
        assertTrue(r.exactMatches("달걀").isNotEmpty() && r.exactMatches("달걀").all { it.category == "계란" })

    @Test fun `띄어쓰기가 달라도 맞는다`() = assertTrue(r.exactMatches("그릭요거트").size >= 10)

    @Test fun `카탈로그에 없는 단어는 0건`() {
        assertEquals(0, r.exactMatches("하몽").size)
        assertEquals(0, r.exactMatches("와인").size)
        assertEquals(0, r.exactMatches("후라이팬").size)
    }

    @Test fun `슬롯 검색은 카테고리 안에서만, 검색어가 하나는 맞아야 한다`() {
        val slot = Slot("캠핑 용품", SlotOrigin.EXPANDED, setOf("생활용품"), listOf("종이컵", "나무젓가락"))
        val found = r.searchSlot(slot, limit = 10)
        assertTrue(found.isNotEmpty())
        assertTrue(found.all { it.category == "생활용품" })
        assertTrue(found.none { it.name.contains("화장지") })
    }

    @Test fun `상한 가격과 제외 목록을 지킨다`() {
        val slot = Slot("고기", SlotOrigin.EXPANDED, setOf("정육"))
        val first = r.searchSlot(slot, maxPrice = 40_000, limit = 15)
        assertTrue(first.all { it.price <= 40_000 })
        val again = r.searchSlot(slot, maxPrice = 40_000, exclude = first.map { it.id }.toSet(), limit = 15)
        assertTrue(again.none { it in first })
    }

    @Test fun `같은 상품의 다른 용량은 하나만`() {
        val found = r.searchSlot(Slot("우유", SlotOrigin.USER, queries = listOf("연세우유")), limit = 10)
        // 연세우유 멸균우유 200ml x 24 / x 24 x 2 는 한 줄로 묶인다.
        assertEquals(1, found.count { it.name.startsWith("연세우유 멸균우유") })
    }

    @Test fun `없는 품목만 있는 슬롯은 비어 있다`() =
        assertTrue(r.searchSlot(Slot("조리도구", SlotOrigin.EXPANDED, queries = listOf("후라이팬", "버너"))).isEmpty())
}
