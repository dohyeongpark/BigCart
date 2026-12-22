package com.bigcart.customer

import com.bigcart.customer.ui.home.RecentSearches
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    private fun searches(vararg words: String) = RecentSearches().apply { words.forEach(::add) }

    @Test fun `처음에는 최근 검색이 없다`() = assertEquals(emptyList<String>(), RecentSearches().items.value)

    @Test fun `고른 검색어만 지우고 나머지 순서는 그대로다`() {
        val recent = searches("우유", "베이글", "호두")
        recent.remove("베이글")
        assertEquals(listOf("호두", "우유"), recent.items.value)
    }

    @Test fun `전체 삭제하면 모두 지워지고 다시 검색하면 새로 쌓인다`() {
        val recent = searches("우유", "베이글")
        recent.clear()
        assertEquals(emptyList<String>(), recent.items.value)
        recent.add("호두")
        assertEquals(listOf("호두"), recent.items.value)
    }
}
