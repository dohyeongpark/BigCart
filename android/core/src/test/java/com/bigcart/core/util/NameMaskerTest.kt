package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NameMaskerTest {
    @Test fun `세 글자는 첫 글자만 남긴다`() = assertEquals("박○○", NameMasker.mask("박도형"))
    @Test fun `두 글자`() = assertEquals("홍○", NameMasker.mask("홍길"))
    @Test fun `네 글자`() = assertEquals("남○○○", NameMasker.mask("남궁민수"))
    @Test fun `한 글자는 모두 가린다`() = assertEquals("○", NameMasker.mask("A"))
    @Test fun `null 과 공백은 빈 문자열`() {
        assertEquals("", NameMasker.mask(null))
        assertEquals("", NameMasker.mask("   "))
    }
    @Test fun `앞뒤 공백은 무시한다`() = assertEquals("국○○", NameMasker.mask(" 국가희 "))
}
