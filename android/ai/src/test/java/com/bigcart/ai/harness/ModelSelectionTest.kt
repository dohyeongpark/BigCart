package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 추천 방식(2026-12-21): 앱이 후보를 찾고, 모델은 후보표 안에서 고르고 이유·답변을 쓴다. 앱이 다시 검사한다.
 * 가짜 모델로 돌린다(실기기 테스트는 하지 않음).
 */
class ModelSelectionTest {

    private class ScriptedEngine(private val outputs: List<String>) : LlmEngine {
        val users = mutableListOf<String>()
        val systems = mutableListOf<String>()
        override suspend fun isAvailable() = true
        override suspend fun generate(system: String, user: String): String {
            // 이 테스트는 선택 단계만 본다. 의도 파악은 형식 오류로 돌려보내 규칙 계획을 쓰게 한다(IntentChatTest 가 따로 확인).
            if (system == PromptBuilder.UNDERSTAND_SYSTEM) return ""
            systems += system; users += user
            return outputs.getOrElse(users.size - 1) { "" }
        }
    }

    private suspend fun rec(engine: LlmEngine, text: String) =
        ShoppingAgent(engine, ServerCatalog.items).run(text) as ShoppingAgent.Outcome.Recommended

    @Test fun `모델 이유는 슬롯 이름과 함께, 답변은 그대로 쓴다`() = runTest {
        val engine = ScriptedEngine(listOf("""{"pick":[[1,1,"숯불에 굽기 좋아요"],[2,1,"아침에 간단히"]],"say":"캠핑에 맞춰 고기 위주로 골랐어요."}"""))
        val out = rec(engine, "2박3일 캠핑 고기 위주로 10만원")
        assertEquals(RecommendationSource.MODEL, out.source)
        assertTrue(out.candidates.first().reason.endsWith(" · 숯불에 굽기 좋아요"))
        assertEquals("캠핑에 맞춰 고기 위주로 골랐어요.", out.modelMessage)
    }

    @Test fun `숫자 든 이유·답변은 버리고 하네스 문구로`() = runTest {
        val engine = ScriptedEngine(listOf("""{"pick":[[1,1,"9,900원 최저가"]],"say":"총 12,000원이에요."}"""))
        val out = rec(engine, "우유 추천")
        val c = out.candidates.first()
        assertTrue("하네스 이유여야 함: ${c.reason}", c.reason.none(Char::isDigit) && !c.reason.contains("최저가"))
        assertNull(out.modelMessage)
    }

    @Test fun `후보표는 최대 20행이고 모델에게 가격 계산을 맡기지 않는다`() = runTest {
        val engine = ScriptedEngine(listOf("""{"pick":[[1,1]]}"""))
        rec(engine, "4인 가족 일주일 장보기 15만원")
        val rows = engine.users.last().lines().count { Regex("""^\d+\|""").containsMatchIn(it) }
        assertTrue("행 $rows", rows in 1..ShoppingAgent.MAX_TABLE_ROWS)
        assertTrue(engine.systems.last().contains("후보표에서만"))
    }

    @Test fun `후보표 밖 번호만 고르면 규칙 기반으로 넘어간다`() = runTest {
        val out = rec(ScriptedEngine(listOf("""{"pick":[[99,1,"좋아요"]],"say":"골랐어요"}""")), "아침 거리")
        assertEquals(RecommendationSource.RULE_BASED, out.source)
        assertNull(out.modelMessage)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test fun `이유·답변 없이 번호만 내도 동작한다(이전 형식)`() = runTest {
        val out = rec(ScriptedEngine(listOf("""{"pick":[[1,2]]}""")), "우유랑 계란")
        assertEquals(RecommendationSource.MODEL, out.source)
        assertNull(out.modelMessage)
    }

    @Test fun `모델이 가격을 지어내도 카탈로그 가격으로 덮어쓴다`() = runTest {
        val out = rec(ScriptedEngine(listOf("""{"pick":[[1,1,"맛있어요"]],"say":"좋은 선택이에요."}""")), "우유 추천")
        val c = out.candidates.first()
        assertEquals(ServerCatalog.byId.getValue(c.productId).price, c.unitPrice)
    }
}
