package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 정보가 부족하면 되묻고, 다음 말을 앞말과 이어 읽는다. */
class AskBackTest {

    private class FakeEngine(private val understand: List<String>) : LlmEngine {
        val users = mutableListOf<String>()
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String =
            if (system == PromptBuilder.UNDERSTAND_SYSTEM) understand.getOrElse(users.size) { "" }.also { users += user } else ""
    }

    private fun u(intent: String, find: String = "", say: String = "") = """{"intent":"$intent","want":"","find":[$find],"not":[],"say":"$say"}"""
    private fun agent(e: LlmEngine) = ShoppingAgent(e, ServerCatalog.items, month = { 12 })

    @Test fun `모델이 되묻고, 짧은 답은 앞 대화와 함께 모델이 읽는다`() = runTest {
        val e = FakeEngine(listOf(u("ask", say = "어떤 게 필요하세요?"), u("recommend", "\"과일\"")))
        val a = agent(e)
        assertEquals(Outcome.Reply("어떤 게 필요하세요?"), a.run("친구 부탁으로 뭐 좀 사야 하는데"))
        assertTrue((a.run("과일") as Outcome.Recommended).candidates.isNotEmpty())
        assertTrue(e.users[1], "친구 부탁으로" in e.users[1] && "어떤 게 필요하세요?" in e.users[1])
    }

    @Test fun `같은 질문을 거듭하지 않고 골고루 추천한다`() = runTest {
        val a = agent(FakeEngine(List(2) { u("ask", say = "어떤 게 필요하세요?") }))
        a.run("뭐 좀 사야 하는데")
        assertTrue(a.run("글쎄 잘 모르겠네") is Outcome.Recommended)
    }

    @Test fun `되묻기로 읽었어도 찾는 상품이 있으면 추천한다`() = runTest {
        assertTrue(agent(FakeEngine(listOf(u("ask", "\"라면\"", "무엇이 필요하세요?")))).run("출출한데") is Outcome.Recommended)
    }

    @Test fun `상품만 말한 것을 모델이 찾기로 읽어도 추천한다`() = runTest {
        val a = agent(FakeEngine(listOf(u("recommend", "\"채소\""), u("find", "\"고기\""))))
        a.run("저녁 준비해야 하는데")
        assertTrue((a.run("고기") as Outcome.Recommended).candidates.isNotEmpty())
    }

    @Test fun `괄호가 빠진 고르기 답에서도 뒤의 번호를 모두 읽는다`() {
        val raw = """{"pick":[{"n":1,"why":"김치"},"n":2,"why":"두부"},{"n":5,"why":"양파"}],"say":"골랐어요."}"""
        assertEquals(listOf(1, 2, 5), ModelOutputParser.parseSelection(raw).picks.map { it.number })
        assertEquals(listOf(1, 4, 6), ModelOutputParser.parseSelection("""{"pick":[{"n":1,"why":"가"},"n":4,"why":"나"},"n":6,"why":"다"},"say":"골랐어요."}""").picks.map { it.number })
    }

    @Test fun `모델이 없을 때도 같은 문장을 거듭하지 않는다`() = runTest {
        val a = agent(NoModelEngine)
        val first = a.run("음 그게")
        assertEquals(Outcome.Reply(ShoppingAgent.MSG_ASK_BACK), first)
        assertEquals(Outcome.Reply(ShoppingAgent.MSG_ASK_AGAIN), a.run("그러니까"))
    }
}
