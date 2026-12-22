package com.bigcart.shopper

import com.bigcart.shopper.membership.CardGuideSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardGuideSpecTest {
    @Test fun `카드 비율은 신용카드 규격과 같다`() = assertEquals(1.585f, CardGuideSpec.CARD_RATIO, 0.001f)

    @Test fun `10cm 에서 카드는 화면 폭의 약 78퍼센트다`() = assertEquals(0.776f, CardGuideSpec.widthFraction, 0.001f)

    @Test fun `더 가까우면 틀보다 크고 더 멀면 작다`() {
        assertTrue(CardGuideSpec.widthFractionAt(80f) > CardGuideSpec.widthFraction)
        assertTrue(CardGuideSpec.widthFractionAt(130f) < CardGuideSpec.widthFraction)
    }

    @Test fun `카드 틀은 사진 칸 안에 들어간다`() {
        assertTrue(CardGuideSpec.widthFraction < 1f)
        // 사진 칸 폭을 1 로 봤을 때의 높이 비교.
        assertTrue(CardGuideSpec.widthFraction / CardGuideSpec.CARD_RATIO < 1f / CardGuideSpec.FRAME_RATIO)
    }
}
