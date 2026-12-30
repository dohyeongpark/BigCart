package com.bigcart.core.network

import com.bigcart.core.network.dto.ReviewRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 상품평 본문을 보내기 전에 정리하는 규칙. 서버 ReviewContentTest·PlainMultilineTextValidatorTest 와 같은 경우를 본다. */
class ReviewRuleTest {

    @Test fun `붙여 넣은 글의 탭과 보이지 않는 글자를 거른다`() {
        assertEquals("첫 줄\n둘째 줄", ReviewRule.clean("첫 줄\r\n둘째\t줄"))
        assertEquals("맛있어요", ReviewRule.clean("맛\u200B있\uFEFF어\u202E요\u0000"))
        assertEquals("가\n나\n다", ReviewRule.clean("가\u2028나\r다"))
    }

    @Test fun `그림 글자를 잇는 결합자와 평범한 글은 그대로 둔다`() {
        val shrug = "잘 모르겠어요 \uD83E\uDD37\u200D\u2640\uFE0F"
        assertEquals(shrug, ReviewRule.clean(shrug))
        assertEquals("Café 100% 👍", ReviewRule.clean("Café 100% 👍"))
    }

    @Test fun `줄 끝 공백과 앞뒤 빈 줄을 지우고 이어진 빈 줄은 하나만 남긴다`() {
        assertEquals("첫 줄\n둘째 줄", ReviewRule.normalize("\n\n  첫 줄  \r\n둘째 줄 \n\n"))
        assertEquals("문단 하나\n\n문단 둘\n\n문단 셋", ReviewRule.normalize("문단 하나\n\n\n\n문단 둘\n \n\u3000\n문단 셋"))
        assertEquals("장점\n  - 양이 많다", ReviewRule.normalize("장점\n  - 양이 많다"))
        assertEquals("", ReviewRule.normalize(" \n\n "))
    }

    @Test fun `빈 줄 수백 개는 한 줄 띄운 두 줄이 되고 줄 수는 빈 줄도 센다`() {
        val normalized = ReviewRule.normalize("가" + "\n".repeat(900) + "나")
        assertEquals("가\n\n나", normalized)
        assertEquals(3, ReviewRule.lineCount(normalized))
        assertEquals(ReviewRule.MAX_LINES, ReviewRule.lineCount(ReviewRule.normalize("줄\n".repeat(19) + "줄")))
        assertEquals(21, ReviewRule.lineCount(ReviewRule.normalize("줄\n\n".repeat(10) + "줄")))
    }

    @Test fun `서버가 준 날짜를 월과 일로 바꾸고 형식이 다르면 표시하지 않는다`() {
        assertEquals("12월 28일", ReviewRule.dayLabel("2026-12-28"))
        assertEquals("2월 6일", ReviewRule.dayLabel("2027-02-06"))
        assertNull(ReviewRule.dayLabel(null))
        assertNull(ReviewRule.dayLabel(""))
        assertNull(ReviewRule.dayLabel("2026-13-01"))
        assertNull(ReviewRule.dayLabel("12/28"))
    }
}
