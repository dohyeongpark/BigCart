package com.bigcart.ai.harness

import com.bigcart.ai.harness.ShoppingAgent.Outcome.Recommended
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "ㅇㅇ 추천", "ㅇㅇ 같은 거", "제철 음식" 요청(2026-12-22). 서버 카탈로그 v7 과 규칙 기반 경로로 돌린다. */
class RecommendRequestTest {

    private fun agent(month: Int = 12, engine: LlmEngine = NoModelEngine) = ShoppingAgent(engine, ServerCatalog.items, { month })
    private suspend fun rec(text: String, month: Int = 12) = agent(month).run(text) as Recommended
    private val Recommended.names get() = candidates.map { it.name }
    private val Recommended.categories get() = candidates.map { ServerCatalog.byId.getValue(it.productId).category }.toSet()

    // ---- ㅇㅇ 추천 ----

    @Test fun `카탈로그 모든 상품 - 이름의 낱말로 추천을 물으면 그 낱말이 든 상품이 맨 앞에 나온다`() = runTest {
        // 상황 사전이 먼저 받는 말(캠핑·치킨 등)과 넓은 종류 이름은 다른 테스트에서 본다.
        val words = ServerCatalog.items.flatMap { Regex("[가-힣]{2,}").findAll(it.name).map { m -> m.value } }.distinct().filter { w ->
            w !in ShoppingDictionary.GENERIC_WORDS && !RelatedGoods.types.containsKey(w) &&
                ShoppingDictionary.occasions.none { !it.dish && it.triggers.containsMatchIn(w) }
        }
        assertTrue("${words.size}", words.size > 300)
        val bad = words.mapNotNull { w ->
            val first = rec("$w 추천해줘").candidates.firstOrNull()?.let { ServerCatalog.byId.getValue(it.productId) }
            val forms = KoreanText.stems(w).flatMap { listOf(it) + ShoppingDictionary.synonyms[it].orEmpty() }
            val ok = first != null && forms.any { f -> first.name.replace(" ", "").contains(f) || first.keywords.any { it.contains(f) } || first.category.contains(f) }
            if (ok) null else "$w→${first?.name}"
        }
        assertEquals("맞지 않는 낱말 $bad", 0, bad.size)
    }

    @Test fun `말끝과 띄어쓰기가 달라도 같은 추천`() = runTest {
        val base = rec("커피 추천").names
        assertTrue(base.isNotEmpty())
        listOf("커피 추천해줘", "커피추천해줘", "커피 추천해주세요", "커피 추천 좀").forEach { assertEquals(it, base, rec(it).names) }
    }

    @Test fun `넓은 종류 이름에 엉뚱한 상품이 섞이지 않는다`() = runTest {
        assertEquals(setOf("정육"), rec("소고기 추천해줘").categories)
        assertEquals(setOf("정육"), rec("고기 추천").categories)
        assertEquals(setOf("수산"), rec("해산물 추천").categories)
        assertTrue("생활용품" !in rec("레몬 추천").categories)
    }

    @Test fun `맞는 상품이 적으면 비슷한 묶음까지만 넓힌다`() = runTest {
        val out = rec("고등어 추천")
        assertTrue(out.names.first().contains("고등어"))
        assertTrue(out.names.drop(1).isNotEmpty() && out.names.drop(1).all { it.contains("연어") || it.contains("참치") })
        // 묶음이 없는 상품은 채우지 않는다
        assertTrue(rec("카레 추천").names.all { it.contains("카레") })
    }

    @Test fun `꾸미는 말은 없는 상품으로 안내하지 않는다`() = runTest {
        listOf("달달한 거 추천해줘", "시원한 거 추천", "얼큰한 거 추천").forEach {
            val out = rec(it)
            assertTrue("$it ${out.notices}", out.notices.isEmpty() && out.candidates.isNotEmpty())
        }
    }

    // ---- ㅇㅇ 같은 거 ----

    @Test fun `방어 같은 거 - 매장에 없다고 알리고 비슷한 생선과 참치를 고른다`() = runTest {
        listOf("방어철인데 방어 같은거 추천", "방어같은거 추천해줘", "방어 추천", "방어철인데 추천해줘").forEach {
            val out = rec(it)
            assertEquals(it, listOf("방어는 매장 상품에 없어서 비슷한 생선으로 골랐어요"), out.notices)
            assertTrue("$it ${out.names}", out.names.all { n -> listOf("연어", "고등어", "참치").any(n::contains) })
            assertTrue(it, out.names.any { n -> n.contains("참치") } && "수산" in out.categories)
        }
    }

    @Test fun `다른 상품도 성격이 가까운 것으로`() = runTest {
        mapOf(
            "대게 같은 거" to "새우", "고등어 비슷한 거" to "연어", "복숭아 같은거" to "사과", "국수 같은 거 추천" to "스파게티",
        ).forEach { (q, expected) -> assertTrue("$q ${rec(q).names}", rec(q).names.any { it.contains(expected) }) }
        assertTrue(rec("고등어 비슷한 거").names.none { it.contains("굴") || it.contains("고등어") })
    }

    @Test fun `X 같은 거와 다른 상품을 같이 말하면 둘 다`() = runTest {
        val out = rec("방어 같은 거랑 우유도 추천")
        assertTrue(out.names.any { it.contains("우유") } && "수산" in out.categories)
    }

    @Test fun `대화 중에 새 상품을 말하면 새 요청으로 본다`() = runTest {
        val a = agent()
        a.run("커피 추천")
        val out = a.run("방어 같은 다른 거 추천해줘") as Recommended
        assertTrue(out.names.toString(), "수산" in out.categories && "커피·차" !in out.categories)
    }

    @Test fun `관련 상품이 없으면 채우지 않는다`() = runTest {
        listOf("샴푸 추천", "맥주 같은 거 추천").forEach {
            val out = rec(it)
            assertTrue(it, out.candidates.isEmpty() && out.notices.single().endsWith("매장 상품에 없어요"))
        }
    }

    // ---- 제철 ----

    @Test fun `제철 음식은 오늘의 달에 맞는 상품만`() = runTest {
        val dec = rec("제철 음식 추천해줘", 12)
        assertEquals(listOf("12월 제철 상품으로 골랐어요"), dec.notices)
        listOf("굴", "감귤", "딸기").forEach { w -> assertTrue("$w ${dec.names}", dec.names.any { it.contains(w) }) }
        val oct = rec("제철 음식 추천해줘", 10)
        assertTrue(oct.names.any { it.contains("갈치") } && oct.names.none { it.contains("딸기") || it.contains("감귤") })
    }

    @Test fun `일 년 열두 달 모두 추천이 있고 수입·냉동은 없다`() = runTest {
        (1..12).forEach { m ->
            val out = rec("제철 음식 추천해줘", m)
            println("${m}월: ${out.names}")
            assertTrue("${m}월 0개", out.candidates.isNotEmpty())
            assertTrue("${m}월 ${out.names}", out.names.none(SeasonCalendar.NOT_SEASONAL::containsMatchIn))
        }
    }

    @Test fun `제철 과일·해산물은 그 종류만, 말한 달이 있으면 그 달로`() = runTest {
        assertEquals(setOf("과일"), rec("제철과일 추천").categories)
        assertEquals(setOf("수산"), rec("겨울 제철 해산물 추천", 7).categories)
        assertEquals(listOf("6월 제철 상품으로 골랐어요"), rec("6월 제철 채소 추천").notices)
        assertEquals(listOf("7월 제철 상품은 지금 매장에 없어요"), rec("7월 제철 과일 추천").notices)
    }

    @Test fun `제철 딸기처럼 상품을 말하면 그 상품으로, 냉동은 뺀다`() = runTest {
        val out = rec("제철 딸기 추천")
        assertTrue(out.names.isNotEmpty() && out.names.all { it.contains("딸기") && !it.contains("냉동") && !it.contains("페루") })
    }

    @Test fun `기본 달은 기기 날짜`() =
        assertEquals(java.time.LocalDate.now().monthValue, SeasonCalendar.currentMonth())

    // ---- 모델 경로 ----

    private class Fixed(private val out: String) : LlmEngine {
        val users = mutableListOf<String>()
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String { users += user; return out }
    }

    @Test fun `모델에게 기준을 알려 주고, 없는 상품을 골랐다는 말은 버린다`() = runTest {
        val lie = Fixed("""{"pick":[[1,1,"기름지고 고소해요"]],"say":"방어를 골랐어요."}""")
        val a = agent(engine = lie).run("방어 같은 거 추천") as Recommended
        assertNull(a.modelMessage)
        assertTrue(lie.users.single().contains("[안내] 방어 상품은 매장에 없다"))
        val ok = Fixed("""{"pick":[[1,1,"기름지고 고소해요"]],"say":"방어와 비슷한 생선으로 골랐어요."}""")
        assertNotNull((agent(engine = ok).run("방어 같은 거 추천") as Recommended).modelMessage)
        val season = Fixed("""{"pick":[[1,1,"지금이 맛있어요"]],"say":"겨울에 맛있는 재료예요."}""")
        agent(engine = season).run("제철 음식 추천해줘")
        assertTrue(season.users.single().contains("[안내] 후보는 모두 12월 제철 재료다."))
    }
}
