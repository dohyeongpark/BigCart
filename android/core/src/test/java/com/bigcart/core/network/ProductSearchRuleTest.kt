package com.bigcart.core.network

import com.bigcart.core.network.dto.ProductSearchRule
import org.junit.Assert.assertEquals
import org.junit.Test

/** 상품 검색 칸의 길이 한도. 서버 ProductSearchRule(50자, 이모지도 한 글자)보다 길게 보내지 않는지 본다. */
class ProductSearchRuleTest {

    @Test fun `한도까지는 그대로 두고 넘는 글자는 버린다`() {
        assertEquals("우유", ProductSearchRule.clean("우유"))
        assertEquals("", ProductSearchRule.clean(""))
        assertEquals("가".repeat(50), ProductSearchRule.clean("가".repeat(50)))
        assertEquals("가".repeat(50), ProductSearchRule.clean("가".repeat(51)))
        assertEquals("가".repeat(50), ProductSearchRule.clean("가".repeat(50) + "나다라"))
    }

    @Test fun `LIKE 특수 문자와 공백은 건드리지 않는다`() {
        // 글자 그대로 찾게 바꾸는 일과 앞뒤 공백 떼기는 서버가 한다.
        assertEquals(" 100%_할인! ", ProductSearchRule.clean(" 100%_할인! "))
    }

    @Test fun `자른 자리가 이모지 한가운데면 그 이모지를 뺀다`() {
        val milk = "\uD83E\uDD5B" // 🥛 (char 두 개)
        assertEquals("가".repeat(49), ProductSearchRule.clean("가".repeat(49) + milk))
        assertEquals("가".repeat(48) + milk, ProductSearchRule.clean("가".repeat(48) + milk + "나"))
        // 이모지만 적으면 char 50개 = 25글자까지 남는다. 서버 한도(50글자) 안이다.
        assertEquals(milk.repeat(25), ProductSearchRule.clean(milk.repeat(30)))
    }
}
