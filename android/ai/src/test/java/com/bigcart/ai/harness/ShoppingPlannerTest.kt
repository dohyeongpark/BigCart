package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingPlanner.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingPlannerTest {
    private val retriever = ProductRetriever(ServerCatalog.items)
    private val planner = ShoppingPlanner(retriever)

    @Test fun `상황 - 캠핑은 사전 슬롯, 사용자가 말한 고기는 USER 로 맨 앞`() {
        val p = planner.plan("2박3일 캠핑 고기 위주로 10만원")
        assertEquals(Kind.OCCASION, p.kind)
        assertEquals("캠핑", p.title)
        assertEquals(SlotOrigin.USER, p.slots.first().origin)
        assertEquals("고기", p.slots.first().label)
        assertTrue(p.slots.any { it.label == "캠핑 용품" && it.origin == SlotOrigin.EXPANDED })
        assertTrue(p.missing.isEmpty())
    }

    @Test fun `일반 장보기는 다른 상황과 같이 잡히면 빠진다`() {
        val p = planner.plan("캠핑 장보기 해줘")
        assertEquals("캠핑", p.title)
    }

    @Test fun `상품 직접 - 우유랑 계란`() {
        val p = planner.plan("우유랑 계란 아침용")
        assertEquals(listOf("우유", "계란"), p.slots.filter { it.origin == SlotOrigin.USER }.map { it.label })
        assertEquals("아침", p.title)
    }

    @Test fun `사용자가 직접 물은 없는 품목은 missing`() {
        assertEquals(listOf("하몽"), planner.plan("하몽 있어?").missing)
        planner.plan("바베큐 할 건데 삼겹살이랑 숯").let { p ->
            // 삼겹살은 매장에 없지만 대신 찾을 돼지고기가 있어 missing 이 아니라 substituted.
            assertEquals(listOf("숯"), p.missing)
            assertEquals(listOf("삼겹살" to "돼지고기"), p.substituted)
        }
        assertEquals(listOf("와인", "하몽"), planner.plan("와인이랑 하몽 추천해줘").missing)
    }

    @Test fun `사전이 넓힌 품목은 missing 이 아니다`() {
        // 캠핑 → 조리도구(후라이팬·버너) 는 카탈로그에 없지만 사용자가 말하지 않았다.
        assertTrue(planner.plan("캠핑 장보기").missing.isEmpty())
        assertTrue(planner.plan("집들이 6명 파티 음식 20만원 안쪽").missing.isEmpty())
    }

    @Test fun `어울림 - 와인 안주는 와인 자체를 넣지 않고 짝 슬롯만`() {
        val p = planner.plan("와인이랑 어울리는 안주 추천해줘")
        assertEquals(Kind.PAIRING, p.kind)
        assertTrue(p.slots.none { it.origin == SlotOrigin.USER })
        assertTrue(p.slots.any { it.label == "치즈" })
        assertTrue(p.missing.isEmpty()) // 와인은 기준 단어라서 안내하지 않는다
    }

    @Test fun `어울림 - 라면이랑 먹을 것은 라면 상품을 뺀다`() {
        val p = planner.plan("라면이랑 같이 먹을 거")
        assertEquals(Kind.PAIRING, p.kind)
        val ramenIds = retriever.exactMatches("라면").map { it.id }.toSet()
        assertTrue(p.slots.all { it.excludeIds.containsAll(ramenIds) })
    }

    @Test fun `유사 - 신라면이랑 비슷한 것은 같은 카테고리에서 신라면을 뺀다`() {
        val p = planner.plan("신라면이랑 비슷한 거")
        assertEquals(Kind.SIMILAR, p.kind)
        val s = p.slots.single()
        assertEquals(setOf("간편식"), s.categories)
        assertTrue(s.excludeIds.isNotEmpty())
        assertTrue(s.excludeIds.all { ServerCatalog.byId.getValue(it).name.contains("신라면") })
    }

    @Test fun `제외 - 견과류 빼고는 견과류 상품을 모든 슬롯에서 뺀다`() {
        val p = planner.plan("견과류 들어간 건 빼고 아이 간식 3만원")
        assertEquals("아이 간식", p.title)
        assertTrue(p.excludeIds.containsAll(retriever.exactMatches("견과류").map { it.id }))
        assertTrue(p.slots.none { it.label == "견과류" })
    }

    @Test fun `X 말고 Y - X 는 빼고 Y 로 찾는다`() {
        val p = planner.plan("만두 말고 다른 간편식")
        assertTrue(p.slots.any { it.label == "간편식" })
        assertTrue(p.excludeIds.containsAll(retriever.exactMatches("만두").map { it.id }))
    }

    @Test fun `X 말고 다른 거 - 직전 계획에서 빼라는 표시`() {
        val p = planner.plan("과일 말고 다른 거")
        assertEquals(Kind.EXCLUDE_ONLY, p.kind)
        assertTrue(p.excludeIds.isNotEmpty())
    }

    @Test fun `사전에도 카탈로그에도 없으면 빈 계획`() {
        val p = planner.plan("좋은 거 추천해줘")
        assertTrue(p.isEmpty)
        assertTrue(p.missing.isEmpty())
    }

    @Test fun `모델 계획은 실제 카테고리만 남긴다`() {
        val base = planner.plan("좋은 거 추천해줘")
        val p = planner.fromModelPlan(listOf("정육", "가전", "채소"), listOf("쌈"), base)
        assertEquals(listOf("정육", "채소", "쌈"), p.slots.map { it.label })
        assertFalse(p.isEmpty)
    }
}
