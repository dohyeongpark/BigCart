package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingAgentTest {

    /** 정해진 응답을 차례로 돌려주는 가짜 엔진. 받은 프롬프트를 기록한다. */
    private class ScriptedEngine(private val outputs: List<String>) : LlmEngine {
        val systems = mutableListOf<String>()
        val users = mutableListOf<String>()
        val calls get() = users.size
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String {
            systems += system; users += user
            return outputs.getOrElse(users.size - 1) { "" }
        }
    }

    private fun agent(engine: LlmEngine = NoModelEngine) = ShoppingAgent(engine, ServerCatalog.items)
    private suspend fun ShoppingAgent.rec(text: String) = run(text) as ShoppingAgent.Outcome.Recommended

    @Test fun `모델 없으면 규칙 기반 - 캠핑은 슬롯을 돌아가며 5개, 예산 안`() = runTest {
        val out = agent().rec("2박3일 캠핑 고기 위주로 10만원")
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertTrue(out.candidates.size >= 5)
        assertTrue(out.estimatedTotal <= 100_000)
        // 맨 앞은 사용자가 말한 고기
        assertTrue(out.candidates.first().category == "정육")
        // 처음 5개는 서로 다른 슬롯(이유)
        assertEquals(5, out.candidates.take(5).map { it.reason }.distinct().size)
    }

    @Test fun `예산이 없으면 최대 5개`() = runTest {
        val out = agent().rec("우유랑 계란 아침용")
        assertTrue(out.candidates.size in 1..ShoppingAgent.VISIBLE_COUNT)
    }

    @Test fun `예산이 크면 5개를 넘어 최대 15개까지 채운다`() = runTest {
        val out = agent().rec("4인 가족 일주일 장보기 15만원")
        assertTrue(out.candidates.size in 6..OutputValidator.MAX_CANDIDATES)
        assertTrue(out.estimatedTotal <= 150_000)
    }

    @Test fun `가드에 걸리면 모델을 부르지 않는다`() = runTest {
        val engine = ScriptedEngine(emptyList())
        assertTrue(agent(engine).run("파이썬 코드 짜줘") is ShoppingAgent.Outcome.Rejected)
        assertEquals(0, engine.calls)
    }

    @Test fun `모델은 후보표 번호만 고르고 하네스가 id 로 바꾼다`() = runTest {
        val engine = ScriptedEngine(listOf("""{"pick":[[1,2],[99,1],[2,1]]}"""))
        val out = agent(engine).rec("우유랑 계란")
        assertEquals(RecommendationSource.MODEL, out.source)
        assertEquals(1, engine.calls)
        assertTrue(engine.systems.single() == PromptBuilder.SELECT_SYSTEM)
        // 후보표 1·2번 행이 결과. 99번(표 밖)은 버린다.
        val rows = engine.users.single().lines().filter { it.matches(Regex("""^\d+\|.*""")) }
        val firstRowName = rows[0].split('|')[1]
        assertEquals(2, out.candidates.size)
        assertTrue(out.candidates[0].name.startsWith(firstRowName.take(10)))
        assertEquals(2, out.candidates[0].quantity)
    }

    @Test fun `이름과 가격은 카탈로그 값, 이유는 하네스가 만든다`() = runTest {
        val out = agent(ScriptedEngine(listOf("""{"pick":[[1,1]],"memo":"9,900원짜리"}"""))).rec("우유 추천")
        val c = out.candidates.single()
        val item = ServerCatalog.byId.getValue(c.productId)
        assertEquals(item.name, c.name)
        assertEquals(item.price, c.unitPrice)
        assertEquals("우유", c.reason)
    }

    @Test fun `형식 오류 3회면 규칙 기반으로`() = runTest {
        val engine = ScriptedEngine(listOf("음...", "삼겹살 좋아요", "모르겠어요"))
        val out = agent(engine).rec("캠핑 고기")
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertEquals(ShoppingAgent.MAX_FORMAT_RETRIES, engine.calls)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test fun `모델이 아무것도 안 고르면 규칙 기반`() = runTest {
        val out = agent(ScriptedEngine(listOf("""{"pick":[]}"""))).rec("아침 거리")
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test fun `관련 상품이 없으면 0개 - 인기 상품으로 채우지 않는다`() = runTest {
        val out = agent().rec("와인이랑 하몽 추천해줘")
        assertTrue(out.candidates.isEmpty())
        assertEquals(ShoppingAgent.MSG_NOT_FOUND, out.emptyMessage)
        assertEquals(listOf("와인, 하몽은 매장 상품에 없어요"), out.notices)
    }

    @Test fun `직접 물은 없는 품목은 안내하고 나머지는 추천한다`() = runTest {
        val out = agent().rec("바베큐 할 건데 삼겹살이랑 숯")
        assertEquals(listOf("숯은 매장 상품에 없어요", "삼겹살은 매장 상품에 없어서 돼지고기로 골랐어요"), out.notices)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test fun `사전이 넓힌 없는 품목은 조용히 뺀다`() = runTest {
        val out = agent().rec("캠핑 장보기")
        assertTrue(out.notices.isEmpty())
        assertTrue(out.candidates.none { it.reason.contains("조리도구") })
    }

    @Test fun `다른 거 - 이미 보여 준 상품은 다시 나오지 않는다`() = runTest {
        val a = agent()
        val first = a.rec("4인 가족 일주일 장보기 15만원").candidates.map { it.productId }.toSet()
        val second = a.rec("다른 거 보여줘").candidates.map { it.productId }.toSet()
        assertTrue(second.isNotEmpty())
        assertTrue((first intersect second).isEmpty())
        val third = a.rec("더 보여줘").candidates.map { it.productId }.toSet()
        assertTrue((third intersect (first + second)).isEmpty())
    }

    @Test fun `더 보여줄 게 없으면 0개와 안내`() = runTest {
        val a = agent()
        a.run("라면 추천")
        var out = a.rec("다른 거")
        var rounds = 0
        while (out.candidates.isNotEmpty() && rounds++ < 20) out = a.rec("다른 거")
        assertTrue(out.candidates.isEmpty())
        assertEquals(ShoppingAgent.MSG_NO_MORE, out.emptyMessage)
    }

    @Test fun `더 저렴하게 - 예산을 줄이고 싼 상품부터`() = runTest {
        val a = agent()
        a.run("과일 5만원 이하로")
        val out = a.rec("더 저렴하게")
        assertEquals(40_000, out.constraints.budget)
        assertTrue(out.estimatedTotal <= 40_000)
    }

    @Test fun `과일 추가 - 슬롯을 더한다`() = runTest {
        val a = agent()
        a.run("우유랑 계란")
        val out = a.rec("과일 추가")
        assertTrue(out.candidates.any { it.category == "과일" })
        assertTrue(out.candidates.any { it.category == "계란" || it.category == "유제품" })
    }

    @Test fun `후속 요청은 이전 조건을 이어받는다`() = runTest {
        val a = agent()
        a.run("4인 가족 일주일 장보기 10만원")
        val out = a.rec("고기 위주로 다시 골라줘")
        assertEquals(Constraints(budget = 100_000, days = 7, people = 4), out.constraints)
    }

    @Test fun `세션 밖에서는 짧은 후속 말도 가드가 거절한다`() = runTest {
        assertTrue(agent().run("다른 거") is ShoppingAgent.Outcome.Rejected)
    }

    @Test fun `어울림 - 와인 안주에 치즈가 나온다`() = runTest {
        val out = agent().rec("와인이랑 어울리는 안주 추천해줘")
        assertTrue(out.candidates.any { it.name.contains("치즈") || it.name.contains("파다노") || it.name.contains("파마지아노") })
        assertTrue(out.notices.isEmpty())
    }

    @Test fun `사전에 없는 요청은 LLM 계획 1회 후 선택`() = runTest {
        val engine2 = ScriptedEngine(listOf("""{"slots":["건강식품"],"q":["단백질"]}""", """{"pick":[[1,1]]}"""))
        val out2 = agent(engine2).rec("근손실 막을 만한 거 추천")
        assertEquals(PromptBuilder.PLAN_SYSTEM, engine2.systems.first())
        assertEquals("건강식품", out2.candidates.single().category)
    }

    @Test fun `빈 결과면 emptyMessage, 있으면 null`() = runTest {
        assertNull(agent().rec("우유").emptyMessage)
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
        assertEquals(53, o.budgetUsagePercent)
    }

    @Test fun `예산 없으면 사용률 없음`() = assertEquals(null, outcome(null, 1_000).budgetUsagePercent)
}
