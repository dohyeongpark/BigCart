package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "더 저렴하게" 라고 했는데 같은 상품이 그대로 나오던 문제(2026-12-23). */
class CheaperTest {
    /** 고를 때마다 후보표 앞 번호 [picks] 를 고르는 모델. */
    private class FakeEngine(private val find: String, private val picks: List<Int> = listOf(1, 2)) : LlmEngine {
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String =
            if (system == PromptBuilder.SELECT_SYSTEM) """{"pick":[${picks.joinToString(",") { """{"n":$it,"why":"좋아요"}""" }}],"say":"골랐어요"}"""
            else """{"intent":"recommend","want":"","find":[$find],"not":[],"say":""}"""
    }
    private fun agent(e: LlmEngine) = ShoppingAgent(e, ServerCatalog.items, month = { 12 })
    private fun visible(o: Outcome.Recommended) = o.candidates.take(ShoppingAgent.VISIBLE_COUNT)
    private fun total(o: Outcome.Recommended) = visible(o).sumOf { it.unitPrice * it.quantity }

    @Test fun `더 저렴하게는 합계가 더 싸고 다른 상품이 있거나, 가장 저렴하다고 답한다`() = runTest {
        val finds = mapOf("과일 추천해줘" to "\"과일\"", "3만원으로 저녁 추천해줘" to "\"고기\",\"채소\"", "고기랑 과자 추천해줘" to "\"고기\",\"과자\"", "라면 추천해줘" to "\"라면\"")
        for ((t, find) in finds) for (e in listOf(FakeEngine(find), FakeEngine(find, listOf(2, 3, 4, 5, 6)), NoModelEngine)) {
            val a = agent(e)
            var before = a.run(t) as? Outcome.Recommended ?: error("$t ${a.run(t)}")
            var cheaperCount = 0
            for (i in 1..30) {
                val out = a.run("더 저렴하게")
                if (out !is Outcome.Recommended) {
                    val low = visible(before).minBy { it.unitPrice }.productId
                    assertEquals(Outcome.Reply(ShoppingAgent.cheapest(ServerCatalog.items.first { it.id == low })), out)
                    break
                }
                assertTrue("$t ${out.candidates}", out.candidates.isNotEmpty())
                assertTrue("$t ${total(before)} -> ${total(out)}", total(out) < total(before))
                assertTrue(t, (visible(out).map { it.productId } - visible(before).map { it.productId }.toSet()).isNotEmpty())
                before = out; cheaperCount++
                assertTrue("$t 끝나지 않음", i < 30)
            }
            if (t in listOf("3만원으로 저녁 추천해줘", "라면 추천해줘")) assertTrue("$t 한 번도 싸지지 않음 ${visible(before).map { it.name to it.unitPrice }}", cheaperCount > 0) // 과일은 처음부터 가장 싼 다섯 가지가 나온다.
        }
    }

    @Test fun `가장 저렴한 상품이면 예산을 줄이지 않고 그렇게 말한다`() = runTest {
        val items = ServerCatalog.items.filter { it.category != "과일" } + ServerCatalog.items.filter { it.category == "과일" }.take(1)
        val a = ShoppingAgent(NoModelEngine, items, month = { 12 })
        a.run("과일 추천해줘")
        assertEquals(Outcome.Reply(ShoppingAgent.cheapest(items.last())), a.run("더 저렴하게"))
        // 이미 보여 준 상품은 "다른 거" 에서 되풀이하지 않는다.
        assertEquals(emptyList<String>(), (a.run("다른 거 보여줘") as Outcome.Recommended).candidates.map { it.name })
    }
}
