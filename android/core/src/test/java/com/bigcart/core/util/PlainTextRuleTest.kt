package com.bigcart.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 서버 PlainTextValidatorTest 와 같은 경우를 본다. */
class PlainTextRuleTest {
    @Test fun `보통 글자와 이모지와 빈 값은 된다`() {
        assertTrue(PlainTextRule.isPlain("라면 같이 나눠요!"))
        assertTrue(PlainTextRule.isPlain("Costco 🍜 3명"))
        assertTrue(PlainTextRule.isPlain(""))
    }

    @Test fun `줄바꿈과 탭 같은 제어 문자는 안 된다`() {
        assertFalse(PlainTextRule.isPlain("빅카트 안내\n환불은 여기로"))
        assertFalse(PlainTextRule.isPlain("라면\t나눠요"))
        assertFalse(PlainTextRule.isPlain("라면\u2028나눠요"))
    }

    @Test fun `보이지 않는 글자와 글자 방향을 바꾸는 문자는 안 된다`() {
        assertFalse(PlainTextRule.isPlain("라면\u200B나눠요"))
        assertFalse(PlainTextRule.isPlain("\u202E요눠나 면라"))
        assertFalse(PlainTextRule.isPlain("\uFEFF라면"))
    }

    @Test fun `보이는 글자가 하나도 없으면 안 된다`() {
        assertFalse(PlainTextRule.isPlain("   "))
        assertFalse(PlainTextRule.isPlain("\u3164\u3164"))
        assertFalse(PlainTextRule.isPlain("\u00A0"))
    }

    @Test fun `짝이 없는 서러게이트는 안 된다`() {
        assertFalse(PlainTextRule.isPlain("라면\uD83C"))
    }
}
