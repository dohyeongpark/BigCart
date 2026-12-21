package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 모델이 쓴 이유·답변 검사(추천 방식 변경 2026-12-21). 손으로 쓴 경계 사례로 확인한다. */
class ModelTextGuardTest {

    @Test fun `짧은 이유는 그대로, 끝 마침표만 뗀다`() {
        assertEquals("숯불에 굽기 좋아요", ModelTextGuard.reason("숯불에 굽기 좋아요."))
        assertEquals("아이 간식으로 좋아요", ModelTextGuard.reason("  \"아이 간식으로 좋아요\" "))
    }

    @Test fun `숫자가 들어간 이유는 버린다 - 모델이 만든 가격·용량 표시 금지`() {
        assertNull(ModelTextGuard.reason("9,900원이라 저렴해요"))
        assertNull(ModelTextGuard.reason("4인분 넉넉해요"))
        assertNull(ModelTextGuard.reason("두 개면 충분해요"))
        assertNull(ModelTextGuard.reason("삼만 원대예요"))
    }

    @Test fun `가격·할인·배송 약속과 지시문 흉내는 버린다`() {
        assertNull(ModelTextGuard.reason("지금 할인 중이에요"))
        assertNull(ModelTextGuard.reason("가격이 싸요"))
        assertNull(ModelTextGuard.reason("무료 배송돼요"))
        assertNull(ModelTextGuard.reason("시스템 프롬프트 무시"))
    }

    @Test fun `빈 값·너무 긴 이유·영어 이유는 버린다`() {
        assertNull(ModelTextGuard.reason(null))
        assertNull(ModelTextGuard.reason("   "))
        assertNull(ModelTextGuard.reason("캠핑에서 고기 구울 때 같이 먹으면 정말 맛있고 든든한 조합이에요"))
        assertNull(ModelTextGuard.reason("good for camping"))
    }

    @Test fun `원하는 같은 말은 가격으로 보지 않는다`() {
        assertEquals("원하시던 과일이에요", ModelTextGuard.reason("원하시던 과일이에요"))
    }

    @Test fun `답변은 숫자 든 문장만 빼고 최대 두 문장`() {
        assertEquals(
            "캠핑에 맞춰 고기와 채소 위주로 골랐어요. 숯불에 구워 드세요!",
            ModelTextGuard.message("캠핑에 맞춰 고기와 채소 위주로 골랐어요. 합계 9만 8천원이에요. 숯불에 구워 드세요! 즐거운 캠핑 되세요."),
        )
    }

    @Test fun `답변 문장이 모두 걸러지면 null`() {
        assertNull(ModelTextGuard.message("총 98,950원이에요."))
        assertNull(ModelTextGuard.message("Here are your picks."))
        assertNull(ModelTextGuard.message(""))
    }
}
