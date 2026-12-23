package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 평가용 고정 요청 20개를 서버 카탈로그(v7)로 가드 + 계획 + 규칙 기반 경로에 돌려 본다(모델 없음).
 * 결과(추천 목록)는 표준 출력으로 남겨 보고서 "AI 적용 결과"에 옮긴다.
 */
class EvalRequestsTest {

    private fun load(): List<Pair<String, String>> =
        javaClass.classLoader!!.getResourceAsStream("eval_requests_v1.txt")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t', limit = 2).let { (e, r) -> e to r } }

    /** 사용자가 직접 물은 단어 중 카탈로그에 없는 것(정답). 나머지 요청은 "없어요" 안내가 없어야 한다. */
    private val expectedNotices = mapOf(
        "바베큐 할 건데 삼겹살이랑 숯" to listOf("숯은 매장 상품에 없어요", "삼겹살은 매장 상품에 없어서 돼지고기로 골랐어요"),
    )

    @Test fun `고정 요청은 20개`() = assertEquals(20, load().size)

    @Test fun `가드 기대 결과와 일치하고, 통과한 요청은 모두 1개 이상 추천`() = runTest {
        val agent = ShoppingAgent(NoModelEngine, ServerCatalog.items)
        val mismatches = mutableListOf<String>()
        load().forEach { (expected, request) ->
            agent.resetSession()
            val out = agent.run(request)
            val actual = if (out is ShoppingAgent.Outcome.Recommended) "ACCEPT" else "REJECT"
            println("[$actual] $request -> " + when (out) {
                is ShoppingAgent.Outcome.Rejected -> out.message
                is ShoppingAgent.Outcome.Reply -> out.message
                is ShoppingAgent.Outcome.Recommended ->
                    out.notices.joinToString("") { "($it) " } + out.candidates.joinToString { "${it.name.take(18)}[${it.reason}]" } +
                        " = ${out.estimatedTotal}원"
            })
            if (actual != expected) mismatches += "$request (기대 $expected, 실제 $actual)"
            if (out is ShoppingAgent.Outcome.Recommended) {
                if (out.candidates.isEmpty()) mismatches += "$request (추천 0개)"
                val budget = out.constraints.budget
                if (budget == null && out.candidates.size > ShoppingAgent.VISIBLE_COUNT) mismatches += "$request (예산 없는데 5개 초과)"
                if (budget != null && out.estimatedTotal > budget) mismatches += "$request (예산 초과)"
                if (out.notices != expectedNotices[request].orEmpty()) mismatches += "$request (안내 ${out.notices})"
            }
        }
        assertEquals("불일치: $mismatches", emptyList<String>(), mismatches)
    }
}
