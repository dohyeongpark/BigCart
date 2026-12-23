package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvoidedGoodsTest {
    private class FakeEngine(private vararg val outs: String) : LlmEngine {
        val users = mutableListOf<String>()
        private var i = 0
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String {
            if (system == PromptBuilder.SELECT_SYSTEM) return "형식 오류"
            users += user
            return outs[minOf(i++, outs.lastIndex)]
        }
    }
    private fun u(intent: String, find: String = "", not: String = "") = """{"intent":"$intent","want":"","find":[$find],"not":[$not],"say":""}"""
    private fun agent(e: LlmEngine) = ShoppingAgent(e, ServerCatalog.items, month = { 12 })
    private suspend fun ShoppingAgent.pick(t: String) = (run(t) as? Outcome.Recommended ?: error("$t ${run(t)}")).candidates.map { it.name }
    private val meat = Regex("고기|닭|치킨|돼지|돈육|목심|햄|소시지|스팸|베이컨|갈비|로스|스테이크|오리|부어스트|후랑크")

    @Test fun `피하는 말과 찾는 말을 구분한다`() {
        for (t in listOf("고기는 빼고", "고기 말고 다른 거", "고기 없는 걸로", "고기 안 들어간 거", "고기는 별로야", "남편이 고기를 별로 안 좋아해", "고기 싫어", "고기 못 먹어", "고기류 제외하고", "고기는 질렸어", "고기는 좀 질린다", "고기빼고", "고기를 못 드셔서"))
            assertEquals(t, setOf("고기"), AvoidedGoods.read(t).avoided)
        assertEquals(setOf("고기", "생선"), AvoidedGoods.read("고기랑 생선은 빼줘").avoided)
        assertEquals(setOf("매운 음식"), AvoidedGoods.read("매운 건 못 먹는 친구가 있어").avoided)
        assertEquals(setOf("매운 음식"), AvoidedGoods.read("매운 라면 말고 안 매운 면 추천해줘").avoided)
        for (t in listOf("고기 추천해줘", "고기 먹고 싶어", "불고기 빼고", "고기 없이는 못 살아", "고기 안 먹은 지 오래됐어", "고기랑 어울리는 거", "고기 좋아하는데 과일은 싫어"))
            assertEquals(t, emptySet<String>(), AvoidedGoods.read(t).avoided)
        assertEquals(AvoidedGoods.Said(setOf("고기"), setOf("닭고기")), AvoidedGoods.read("고기 말고 닭고기"))
    }

    @Test fun `고기는 빼고 - 모델이 앞 상품 이름을 적어도 닭가슴살 샐러드까지 빠지고 야채는 남는다`() = runTest {
        val e = FakeEngine(u("recommend", "\"고기\",\"채소\",\"밥\""), u("change", not = "\"돈육 고추장불고기\",\"샤브샤브 야채모둠\""), u("recommend", "\"고기\",\"만두\",\"채소\""))
        val a = agent(e)
        a.run("3만원으로 4명이 먹을 저녁 추천해줘")
        for (t in listOf("고기는 빼고", "더 저렴하게", "다른 거 보여줘", "저녁 뭐 하지")) {
            val out = a.run(t)
            if (out is Outcome.Recommended) assertEquals(t, emptyList<String>(), out.candidates.map { it.name }.filter { meat.containsMatchIn(it) && "플랜테이블" !in it })
        }
        assertTrue(e.users.last(), "빼기로 한 것 고기" in e.users.last())
        val b = agent(e2()); b.run("저녁 추천해줘 채소랑 고기")
        assertTrue(b.pick("고기는 빼고").any { "야채" in it || "버섯" in it || "양파" in it })
    }
    private fun e2() = FakeEngine(u("recommend", "\"고기\",\"채소\""), u("change", not = "\"샤브샤브 야채모둠\""))

    @Test fun `다시 찾거나 새 대화를 시작하면 푼다`() = runTest {
        val a = agent(FakeEngine(u("recommend", "\"샐러드\",\"고기\"")))
        assertTrue(a.pick("고기 빼고 저녁 추천해줘").none(meat::containsMatchIn))
        assertTrue(a.pick("고기 추천해줘").any(meat::containsMatchIn))
        a.pick("고기 빼고 저녁 추천해줘"); a.resetSession()
        assertTrue(a.pick("저녁거리 골라줘").any(meat::containsMatchIn))
    }

    @Test fun `모델이 거꾸로 읽어도 고기는 어때는 고기를 찾는 말이다`() = runTest {
        val a = agent(FakeEngine(u("recommend", "\"과일\",\"샐러드\""), u("change", not = "\"고기\"")))
        a.run("손님상 추천해줘")
        assertTrue(a.pick("고기는 어때?").any(meat::containsMatchIn))
    }

    @Test fun `피할 것만 말하면 기억하고 무엇을 찾는지 묻는다`() = runTest {
        val a = agent(FakeEngine(u("change", not = "\"고기\""), u("recommend", "\"고기\",\"두부\",\"채소\"")))
        assertEquals("네, 고기는 빼고 찾아 드릴게요. 어떤 걸 찾으세요?", (a.run("남편이 고기를 별로 안 좋아해") as Outcome.Reply).message)
        assertTrue(a.pick("저녁 뭐 하지").none(meat::containsMatchIn))
    }

    @Test fun `고기 말고 닭가슴살은 닭만 남긴다`() = runTest {
        for (e in listOf(FakeEngine(u("recommend", "\"닭가슴살\"", "\"고기\"")), NoModelEngine)) {
            val got = agent(e).pick("고기 말고 닭가슴살 추천해줘")
            assertTrue("$got", got.isNotEmpty() && got.all { "닭" in it })
        }
    }

    @Test fun `해산물, 유제품, 매운 음식도 이름에 그 낱말이 없는 상품까지 뺀다`() = runTest {
        val find = "\"연어\",\"새우만두\",\"참치\",\"치즈\",\"피자\",\"라면\",\"고추장\",\"과일\""
        for ((t, bad) in listOf("해산물 빼고 추천해줘" to "연어|새우|참치|굴", "유제품은 싫어 추천해줘" to "치즈|피자|버터|요거트", "매운 건 못 먹는데 추천해줘" to "고추|신라면|매운|김치|칠리")) for (e in listOf(FakeEngine(u("recommend", find)), NoModelEngine)) {
            val got = (agent(e).run(t) as? Outcome.Recommended)?.candidates.orEmpty().map { it.name }
            assertEquals(t, emptyList<String>(), got.filter { Regex(bad).containsMatchIn(it) })
        }
    }
}
