package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KoreanTextTest {
    @Test fun `공백과 기호를 빼고 소문자로`() = assertEquals("그릭요거트1kg", KoreanText.compact("그릭 요거트 1KG"))

    @Test fun `2-gram`() = assertEquals(setOf("아침", "침거", "거리"), KoreanText.bigrams("아침거리"))

    @Test fun `조사 뗀 후보는 원형이 먼저`() {
        assertEquals(listOf("삼겹살이랑", "삼겹살"), KoreanText.stems("삼겹살이랑"))
        assertEquals(listOf("사과", "사"), KoreanText.stems("사과")) // 쓰는 쪽이 원형부터 본다
        assertEquals(listOf("우유"), KoreanText.stems("우유"))
    }

    @Test fun `종류는 통째로 뗀다`() {
        assertEquals("간식", KoreanText.stems("간식종류로").last())
        assertTrue("간식종" !in KoreanText.stems("간식종류"))
        assertEquals("견과류", KoreanText.stems("견과류").first())
        assertEquals("간식 종류로 추천해줘", KoreanText.spaceCues("간식종류로추천해줘"))
    }

    @Test fun `받침에 따라 은 는`() {
        assertEquals("하몽은", KoreanText.topic("하몽"))
        assertEquals("치즈는", KoreanText.topic("치즈"))
        assertTrue(KoreanText.hasFinalConsonant("숯"))
        assertFalse(KoreanText.hasFinalConsonant("abc"))
    }

    @Test fun `가드용 토큰은 숫자 시작과 한 글자를 뺀다`() =
        assertEquals(listOf("캠핑", "삼겹살"), KoreanText.tokenize("캠핑 3인 삼겹살을 숯"))
}
