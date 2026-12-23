package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Companion.MSG_ASK_ALLERGY
import com.bigcart.ai.harness.ShoppingAgent.Companion.MSG_ASK_ALLERGY_AGAIN
import com.bigcart.ai.harness.ShoppingAgent.Companion.NOTICE_ALLERGY_UNKNOWN
import com.bigcart.ai.harness.ShoppingAgent.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 여러 번 주고받는 알레르기 대화(2026-12-23). 모델이 있으면 모델이 되묻고 답하며, 앱은 재료를 기억해 상품에서 뺀다.
 * 모델이 없을 때는 앱이 정해 둔 질문으로 같은 대화를 이어 간다.
 */
class AllergyDialogueTest {

    /** 정해 둔 순서로 말뜻을 답하는 가짜 모델. */
    private class FakeEngine(private vararg val understand: String) : LlmEngine {
        val users = mutableListOf<String>()
        val selects = mutableListOf<String>()
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String =
            if (system == PromptBuilder.UNDERSTAND_SYSTEM) understand.getOrElse(users.size) { "" }.also { users += user } else "".also { selects += user }
    }
    private fun u(intent: String, find: String = "", allergy: String = "", say: String = "") =
        """{"intent":"$intent","want":"","find":[$find],"not":[],"allergy":[$allergy],"say":"$say"}"""

    private val items = ServerCatalog.items.associateBy { it.id }
    private fun agent(e: LlmEngine = NoModelEngine) = ShoppingAgent(e, ServerCatalog.items, month = { 12 })
    private suspend fun ShoppingAgent.say(text: String) = (run(text) as Outcome.Reply).message
    private suspend fun ShoppingAgent.pick(text: String) = run(text) as Outcome.Recommended
    private fun Outcome.Recommended.risky(vararg labels: String) = candidates.filter { AllergyGuard.isRisky(items.getValue(it.productId), labels.toSet()) }.map { it.name }
    private val nut = "땅콩·견과류"
    private val sea = "갑각류·해산물"

    // ---- 모델이 있을 때 ----

    @Test fun `모델이 쓴 질문과 답을 그대로 보여 주고, 모델이 읽은 재료를 앱이 뺀다`() = runTest {
        val e = FakeEngine(
            u("ask", say = "어떤 음식이 안 맞으세요?"),
            u("chat", allergy = "\"땅콩\",\"새우\"", say = "땅콩과 새우는 빼고 찾아 드릴게요. 어떤 걸 드시고 싶으세요?"),
            u("recommend", "\"과자\",\"새우\",\"견과류\",\"과일\""),
        )
        val a = agent(e)
        assertEquals("어떤 음식이 안 맞으세요?", a.say("알러지가 있어요"))
        assertEquals("땅콩과 새우는 빼고 찾아 드릴게요. 어떤 걸 드시고 싶으세요?", a.say("땅콩이랑 새우요"))
        val out = a.pick("과일 추천해줘")
        assertEquals(emptyList<String>(), out.risky(nut, sea))
        assertTrue("상품 단어뿐인 말도 앞 대화와 함께 모델이 읽는다", e.users.size == 3 && "알러지가 있어요" in e.users[2])
        assertTrue(e.users[2], "[기억] 알레르기 $nut, $sea" in e.users[2])
        assertTrue(e.selects.first(), "땅콩이랑 새우요" in e.selects.first())
    }

    @Test fun `모델이 추천이라고 쓰고 되물어도 그 질문을 보여 주고, 답을 들으면 모델의 말로 받는다`() = runTest {
        val a = agent(FakeEngine(
            u("recommend", say = "혹시 피해야 할 재료가 있나요?"),
            u("ask", say = "우유와 계란은 빼 드릴게요. 어떤 간식을 찾으세요?"),
        ))
        assertEquals("혹시 피해야 할 재료가 있나요?", a.say("아이가 알레르기가 있는데 간식 추천해줘"))
        assertEquals("우유와 계란은 빼 드릴게요. 어떤 간식을 찾으세요?", a.say("우유랑 계란이요"))
        assertTrue(a.avoids("우유") && a.avoids("계란"))
    }

    @Test fun `이번 말에서 들은 재료도 모델에게 알려 주고, 함께 말한 종류에서 고른다`() = runTest {
        val e = FakeEngine(u("recommend", say = "어떤 디저트를 찾으세요?"))
        val out = agent(e).pick("과일 알러지 있는데 디저트 추천해줘")
        assertTrue(e.users.single(), "[기억] 알레르기 과일" in e.users.single())
        assertTrue("${out.candidates}", out.candidates.isNotEmpty() && out.candidates.all { it.category == "디저트" })
        val few = agent(FakeEngine(u("recommend", "\"마카롱\",\"초콜릿\""))).pick("달달한 간식 추천해줘")
        assertTrue("${few.candidates}", few.candidates.size >= 3)
    }

    @Test fun `찾는 상품이 알레르기 때문에 모두 빠지면 그렇다고 말한다`() = runTest {
        val a = agent(FakeEngine(u("chat", say = "견과류는 빼 드릴게요."), u("recommend", "\"빵\",\"식빵\"")))
        a.run("견과류 알러지 있어요")
        val said = a.say("빵 종류로 볼래")
        assertTrue(said, "견과류" in said && "뺐어요" in said)
    }

    @Test fun `방금 들은 알레르기를 모델이 다시 물으면 앱의 말로 바꾼다`() = runTest {
        for (say in listOf("우유와 계란이 알레르기인가요?", "견과류에 알레르기가 있으시군요. 어떤 음식에 알레르기가 있으신지 알려 주세요.")) {
            val e = FakeEngine(u("ask", say = "어떤 음식에 알레르기가 있나요?"), u("ask", say = say))
            val a = agent(e)
            a.run("아이가 알레르기가 있는데 간식 추천해줘")
            assertEquals(AllergyGuard.remembered(setOf("우유", "계란")), a.say("우유랑 계란이요"))
            assertTrue(e.users.last(), "[기억] 알레르기 우유, 계란" in e.users.last())
        }
    }

    @Test fun `알레르기 재료가 매장에 없어도 비슷한 상품으로 바꾸지 않는다`() = runTest {
        val out = agent(FakeEngine(u("recommend", "\"쿠키\",\"마카롱\""))).pick("복숭아 알레르기 있는 친구랑 먹을 디저트 골라줘")
        assertTrue("${out.notices}", out.notices.none { "비슷한" in it })
        assertTrue("${out.candidates}", out.candidates.isNotEmpty() && out.candidates.none { it.category == "과일" })
    }

    @Test fun `모델이 재료를 적지 않아도 앱이 놓치지 않는다`() = runTest {
        val a = agent(FakeEngine(u("ask", say = "무엇에 알레르기가 있으세요?"), u("recommend", "\"새우\",\"과일\""), u("recommend", "\"견과류\",\"과일\"")))
        a.say("알러지가 있어요")
        assertEquals(emptyList<String>(), a.pick("새우요").risky(sea))
        assertEquals(emptyList<String>(), a.pick("땅콩 알러지도 있는데 간식 추천해줘").risky(nut, sea))
    }

    @Test fun `모델이 재료를 모른 채 추천하면 아직 못 뺐다고 알리고, 먹어도 된다는 말은 막는다`() = runTest {
        val out = agent(FakeEngine(u("recommend", "\"과자\""))).pick("알러지 있는데 간식 추천해줘")
        assertEquals(NOTICE_ALLERGY_UNKNOWN, out.notices.first())
        val said = agent(FakeEngine(u("chat", allergy = "\"땅콩\"", say = "이 과자는 드셔도 괜찮아요."))).say("땅콩 알러지 있어요")
        assertFalse(said, "괜찮" in said)
        assertTrue(said, nut in said)
    }

    @Test fun `모델이 형식을 계속 틀려도 알레르기는 이어 간다`() = runTest {
        val a = agent(FakeEngine())
        assertEquals(MSG_ASK_ALLERGY, a.say("알러지가 있어요"))
        assertTrue(nut in a.say("땅콩이요"))
    }

    @Test fun `과일 알러지는 과일을 찾는 말이 아니다 - 딸기, 망고, 주스까지 뺀다`() = runTest {
        val fruit = Regex("딸기|망고|블루베리|바나나|사과|감귤|키위|포도|배7|단감|아보카도|자두|주스|과일|크랜베리")
        val texts = listOf("과일 알러지", "과일 알러지가 있어요", "과일알레르기 있는데 간식 추천해줘", "저 과일 알러지라서 과일 말고 다른 거 추천해줘", "아이가 과일 알레르기야 간식 뭐가 좋을까")
        // 모델이 "과일" 이라는 낱말만 보고 과일을 찾으라고 잘못 읽어도 나오면 안 된다.
        val wrong = u("recommend", "\"과일\",\"딸기\",\"과자\",\"주스\"")
        for (t in texts) for (a in listOf(agent(FakeEngine(wrong, wrong, wrong)), agent())) {
            for (o in listOf(a.run(t), a.run("간식 추천해줘"), a.run("다른 거 보여줘"))) {
                if (o is Outcome.Recommended) assertEquals("$t", emptyList<String>(), o.candidates.filter { fruit.containsMatchIn(it.name) }.map { it.name })
                assertFalse("$t $o", o is Outcome.Reply && o.message == MSG_ASK_ALLERGY)
            }
            assertTrue(t, a.avoids("과일"))
        }
    }

    // ---- 모델이 없을 때 ----

    @Test fun `되묻고 기억해서 뒤의 추천에서 계속 뺀다`() = runTest {
        for (first in listOf("알러지가 있어요", "알레르기 있어", "앨러지가 있어요", "저 알러지 있어요!", "아이가 알러지가 있어", "음식 알레르기가 있습니다")) {
            val a = agent()
            assertEquals(first, MSG_ASK_ALLERGY, a.say(first))
            val got = a.say("땅콩이랑 새우요")
            assertTrue(got, nut in got && sea in got && "기억" in got && got.endsWith("?"))
            for (t in listOf("간식 추천해줘", "다른 거 보여줘", "과일 추천해줘")) {
                assertEquals("$first / $t", emptyList<String>(), a.pick(t).risky(nut, sea))
            }
            for (t in listOf("수산물 추천해줘", "견과류 추천해줘")) assertTrue("$first / $t", "뺐어요" in a.say(t))
        }
    }

    @Test fun `되묻기 전에 한 부탁을 이어서 한다`() = runTest {
        val a = agent()
        assertEquals(MSG_ASK_ALLERGY, a.say("알러지 있는데 간식 추천해줘"))
        val out = a.pick("우유요")
        assertTrue(out.candidates.isNotEmpty())
        assertEquals(emptyList<String>(), out.risky("우유"))
        assertEquals(MSG_ASK_ALLERGY, agent().say("알러지 없는 걸로 추천해줘"))
    }

    @Test fun `답하지 않고 다른 것을 찾으면 막지 않고 아직 못 뺐다고 알린다`() = runTest {
        val a = agent()
        a.say("알러지가 있어요")
        val out = a.pick("만두 추천해줘")
        assertEquals(NOTICE_ALLERGY_UNKNOWN, out.notices.first())
        // 뒤늦게 답하면 그 부탁을 다시 한다.
        assertEquals(emptyList<String>(), a.pick("아 새우요").risky(sea))
        val b = agent()
        b.say("알러지가 있어요")
        assertTrue("찾는 상품을 재료로 읽지 않는다", b.pick("라면이랑 김치 사려고요").candidates.any { "라면" in it.name })
    }

    @Test fun `못 알아들으면 한 번 더 묻고 그다음에는 붙잡지 않는다`() = runTest {
        val a = agent()
        a.say("알러지가 있어요")
        assertEquals(MSG_ASK_ALLERGY_AGAIN, a.say("그거 있잖아요"))
        assertFalse(a.say("음 그게요") == MSG_ASK_ALLERGY_AGAIN)
        val b = agent()
        b.say("알러지가 있어요")
        assertEquals(ShoppingAgent.MSG_ALLERGY_NOT_SURE, b.say("잘 모르겠어요"))
        val c = agent()
        c.say("알러지가 있어요")
        assertEquals(ShoppingAgent.MSG_NO_ALLERGY, c.say("아니요 없어요"))
    }

    @Test fun `재료를 함께 말하면 되묻지 않고, 목록에 없는 재료도 기억한다`() = runTest {
        assertTrue("소고기" in agent().say("소고기 알러지가 있어요"))
        val a = agent()
        val said = a.say("키위 알레르기 있어요")
        assertTrue(said, "키위" in said && "이름에 적힌 것만" in said)
        val out = a.pick("과일 추천해줘")
        assertTrue(out.candidates.isNotEmpty() && out.candidates.none { "키위" in it.name })
        assertTrue(out.notices.any { "포장의 알레르기 표시" in it })
        assertTrue(agent().say("새우 먹으면 두드러기 나요").contains(sea))
    }

    @Test fun `더하고 빼고 다시 물을 수 있다`() = runTest {
        val a = agent()
        a.say("땅콩 알러지 있어요")
        assertTrue(a.say("우유 알레르기도 있어요").let { nut in it && "우유" in it })
        assertTrue(a.say("내 알러지 뭐였지?").let { nut in it && "우유" in it })
        assertFalse(nut in a.say("땅콩 알레르기는 없어요"))
        assertEquals(ShoppingAgent.MSG_NO_ALLERGY, a.say("알레르기는 이제 없어요"))
        assertTrue(a.pick("견과류 추천해줘").candidates.isNotEmpty())
        a.resetSession()
        assertEquals(MSG_ASK_ALLERGY, a.say("알러지가 있어요"))
    }

    @Test fun `찾는 상품은 재료로 읽지 않는다`() = runTest {
        assertEquals(setOf(nut), AllergyGuard.read("땅콩 알러지 있는데 우유 추천해줘", false) { true }.added)
        assertTrue(agent().pick("땅콩 알러지 있는데 우유 추천해줘").candidates.any { "우유" in it.name })
        assertEquals(setOf(sea), AllergyGuard.read("땅콩 알레르기는 없고 새우 알레르기가 있어", false) { false }.added)
        assertEquals(setOf(nut, sea), AllergyGuard.read("땅콩 알레르기 있고 새우도 못 먹어요", false) { false }.added)
        for (t in listOf("게", "게요", "게랑 밀", "밀이요")) assertTrue(t, AllergyGuard.read(t, true) { false }.added.isNotEmpty())
        for (t in listOf("이게요", "그게", "밀키트")) assertTrue(t, AllergyGuard.read(t, true) { false }.added.isEmpty())
    }

    @Test fun `이미 보여 준 추천에 그 재료가 있으면 다시 고른다`() = runTest {
        val a = agent()
        assertTrue(a.pick("견과류랑 과일 추천해줘").risky(nut).isNotEmpty())
        val out = a.pick("아 저 땅콩 알러지 있어요")
        assertTrue(out.candidates.isNotEmpty())
        assertEquals(emptyList<String>(), out.risky(nut))
    }

    @Test fun `반려동물과 음식이 아닌 알레르기`() = runTest {
        assertEquals("강아지 간식은 매장 상품에 없어요.", agent().say("강아지가 알러지 있는데 간식 추천해줘"))
        assertEquals(ShoppingAgent.MSG_ASK_FOOD_ALLERGY, agent().say("꽃가루 알레르기 있어요"))
    }

    @Test fun `알러지라는 말을 없는 상품으로 안내하지 않는다`() = runTest {
        val engines = listOf("", "\"간식\"", "\"알러지\",\"간식\"").map { find ->
            object : LlmEngine {
                override suspend fun isAvailable() = true
                override suspend fun generate(system: String, user: String) =
                    if (system == PromptBuilder.SELECT_SYSTEM) "형식 오류" else """{"intent":"recommend","want":"","find":[$find],"not":[],"say":""}"""
            }
        } + NoModelEngine
        for (word in listOf("알러지", "알레르기", "앨러지", "알레지", "알러쥐", "두드러기")) for (e in engines) for (t in listOf(
            "내가 과일하고 견과류 ${word}가 있는데 간식으로 추천할 만한 상품이 있을까?", "우유 ${word}가 있는데 간식 추천해줘", "땅콩 $word 있는 아이 간식 추천해줘",
        )) {
            val out = ShoppingAgent(e, ServerCatalog.items).run(t)
            val said = if (out is Outcome.Recommended) out.notices.joinToString("\n") else (out as Outcome.Reply).message
            assertTrue("$t $said", "매장 상품에 없어요" !in said)
            assertTrue("$t $said", out !is Outcome.Recommended || out.candidates.isNotEmpty())
        }
    }

    @Test fun `안내는 두 번째부터 짧다`() = runTest {
        val a = agent()
        a.say("땅콩 알러지 있어요")
        val first = a.pick("과일 추천해줘").notices.single()
        val second = a.pick("채소 추천해줘").notices.single()
        assertTrue(second.length < first.length && "포장의 알레르기 표시" in second)
    }
}
