package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 알레르기가 있는 고객의 추천. 뺄 상품과 안내는 모델이 아니라 앱이 정한다. */
class AllergyGuardTest {

    private class FakeEngine(private val understand: List<String>, private val select: String = "") : LlmEngine {
        var turn = 0
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String) =
            if (system == PromptBuilder.UNDERSTAND_SYSTEM) understand.getOrElse(turn++) { "" } else select
    }

    private val nut = setOf("땅콩·견과류")
    private val ask = "땅콩 알러지 있는데 땅콩 없는걸 추천해줘"
    private fun agent(e: LlmEngine) = ShoppingAgent(e, ServerCatalog.items, month = { 12 })
    private fun risky(o: Outcome.Recommended) = o.candidates.filter { c -> AllergyGuard.isRisky(ServerCatalog.items.first { it.id == c.productId }, nut) }.map { it.name }

    private fun assertSafe(o: Outcome) {
        o as Outcome.Recommended
        assertTrue("${risky(o)}", risky(o).isEmpty())
        assertTrue("${o.notices}", o.notices.any { "포장의 알레르기 표시" in it })
    }

    @Test fun `모델이 없어도 땅콩과 견과 상품을 빼고 추천한다`() = runTest {
        val out = agent(NoModelEngine).run(ask)
        assertSafe(out)
        assertTrue((out as Outcome.Recommended).candidates.isNotEmpty())
    }

    @Test fun `모델이 견과나 과자를 찾으라고 해도 빠진다`() = runTest {
        for (find in listOf("[]", "[\"땅콩\"]", "[\"과자\",\"아몬드\",\"과일\"]", "[\"초콜릿\",\"시리얼\",\"빵\"]")) for (intent in listOf("recommend", "question", "chat", "off")) {
            assertSafe(agent(FakeEngine(listOf("""{"intent":"$intent","find":$find,"not":["땅콩"],"say":""}"""))).run(ask))
        }
    }

    @Test fun `다음 요청에도 계속 지키고, 새 대화에서는 잊는다`() = runTest {
        val a = agent(NoModelEngine)
        a.run(ask)
        assertSafe(a.run("다른 거 보여줘"))
        assertSafe(a.run("견과류 추천해줘"))
        a.resetSession()
        val fresh = a.run("견과류 추천해줘") as Outcome.Recommended
        assertTrue(risky(fresh).isNotEmpty())
        assertTrue(fresh.notices.isEmpty())
    }

    @Test fun `모델이 안전하다고 약속하는 말은 보여 주지 않는다`() = runTest {
        val select = """{"pick":[{"n":1,"why":"땅콩이 없어서 안전해요"}],"say":"땅콩 걱정 없는 과일로 골랐어요."}"""
        val out = agent(FakeEngine(listOf("""{"intent":"recommend","find":["과일"],"not":["땅콩"],"say":""}"""), select)).run(ask) as Outcome.Recommended
        assertNull(out.modelMessage)
        assertTrue(out.candidates.none { "안전" in it.reason || "땅콩" in it.reason })
    }

    @Test fun `먹어도 되는지 물으면 답하지 않고 포장 확인을 안내한다`() = runTest {
        val a = agent(FakeEngine(listOf("""{"intent":"question","find":[],"not":[],"say":"네, 드셔도 돼요."}""")))
        assertEquals(ShoppingAgent.MSG_CHECK_LABEL, (a.run("아이가 땅콩 알레르기 있는데 이거 먹어도 돼?") as Outcome.Reply).message)
    }

    @Test fun `모르는 알레르기면 추천하지 않고 되묻는다`() = runTest {
        assertEquals(ShoppingAgent.MSG_UNKNOWN_ALLERGY, (agent(NoModelEngine).run("복숭아 알레르기 있는데 간식 추천해줘") as Outcome.Reply).message)
        assertFalse(AllergyGuard.mentions("알레르기는 없어"))
        assertTrue(AllergyGuard.mentions("우유 알러지가 있어"))
    }
}
