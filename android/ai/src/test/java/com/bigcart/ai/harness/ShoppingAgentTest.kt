package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingAgentTest {

    /** 정해진 응답을 차례로 돌려주는 가짜 엔진. */
    private class ScriptedEngine(private val outputs: List<String>) : LlmEngine {
        var calls = 0
        override suspend fun isAvailable() = true
        override suspend fun generate(prompt: String): String = outputs.getOrElse(calls++) { """{"tool":"finish","args":{}}""" }
    }

    @Test fun `모델 없으면 규칙 기반으로 동작`() = runTest {
        val agent = ShoppingAgent(NoModelEngine, TestCatalog.items)
        val out = agent.run("캠핑 고기 5만원") as ShoppingAgent.Outcome.Recommended
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test fun `가드에 걸리면 모델을 부르지 않는다`() = runTest {
        val engine = ScriptedEngine(emptyList())
        val out = ShoppingAgent(engine, TestCatalog.items).run("파이썬 코드 짜줘")
        assertTrue(out is ShoppingAgent.Outcome.Rejected)
        assertEquals(0, engine.calls)
    }

    @Test fun `모델 후보는 출력 검증을 거친다`() = runTest {
        val engine = ScriptedEngine(
            listOf(
                """{"tool":"searchProducts","args":{"query":"치킨"}}""",
                """{"tool":"addCandidate","args":{"productId":4,"qty":1,"reason":"파티"}}""",
                """{"tool":"addCandidate","args":{"productId":777,"qty":1,"reason":"환각"}}""",
                """{"tool":"finish","args":{}}""",
            ),
        )
        val out = ShoppingAgent(engine, TestCatalog.items).run("파티용 치킨 추천") as ShoppingAgent.Outcome.Recommended
        assertEquals(RecommendationSource.MODEL, out.source)
        assertEquals(listOf(4L), out.candidates.map { it.productId })
        assertEquals("로티세리 치킨", out.candidates.single().name)
    }

    @Test fun `형식 오류 3회면 규칙 기반으로 폴백`() = runTest {
        val engine = ScriptedEngine(listOf("음...", "삼겹살 좋아요", "모르겠어요"))
        val out = ShoppingAgent(engine, TestCatalog.items).run("캠핑 고기") as ShoppingAgent.Outcome.Recommended
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertEquals(3, engine.calls)
    }

    @Test fun `도구 호출은 8회에서 멈춘다`() = runTest {
        val engine = ScriptedEngine(List(20) { """{"tool":"addCandidate","args":{"productId":5,"qty":1,"reason":"과일"}}""" })
        val out = ShoppingAgent(engine, TestCatalog.items).run("과일 추천") as ShoppingAgent.Outcome.Recommended
        assertEquals(ShoppingAgent.MAX_TOOL_CALLS, engine.calls)
        assertEquals(8, out.candidates.single().quantity) // 중복 합산
    }

    @Test fun `후속 요청은 이전 조건을 이어받는다`() = runTest {
        val agent = ShoppingAgent(NoModelEngine, TestCatalog.items)
        agent.run("4인 가족 일주일 장보기 10만원")
        val out = agent.run("고기 위주로 다시 골라줘") as ShoppingAgent.Outcome.Recommended
        assertEquals(Constraints(budget = 100_000, days = 7, people = 4), out.constraints)
    }

    @Test fun `모델이 빈 후보를 내면 규칙 기반으로 폴백`() = runTest {
        val engine = ScriptedEngine(listOf("""{"tool":"finish","args":{}}"""))
        val out = ShoppingAgent(engine, TestCatalog.items).run("아침 거리") as ShoppingAgent.Outcome.Recommended
        assertEquals(RecommendationSource.RULE_BASED, out.source)
    }
}

class OutcomeDisplayTest {
    private fun outcome(budget: Int?, vararg prices: Int) = ShoppingAgent.Outcome.Recommended(
        candidates = prices.mapIndexed { i, p -> Candidate(i.toLong(), "상품$i", "기타", p, 1, "") },
        source = RecommendationSource.RULE_BASED,
        constraints = Constraints(budget = budget),
        dropped = emptyList(),
    )

    @Test fun `기획서 예시 - 예산 5만원 중 26460원이면 53퍼센트`() {
        val o = outcome(50_000, 8_990, 9_490, 7_980)
        assertEquals(26_460, o.estimatedTotal)
        assertEquals(53, o.budgetUsagePercent) // 52.92 → 반올림 53 (기획서 화면과 같음)
    }

    @Test fun `예산 없으면 사용률 없음`() = assertEquals(null, outcome(null, 1_000).budgetUsagePercent)
}
