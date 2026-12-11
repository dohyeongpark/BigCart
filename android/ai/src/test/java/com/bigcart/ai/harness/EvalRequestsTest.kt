package com.bigcart.ai.harness

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 평가용 고정 요청 20개로 가드 + 규칙 기반 경로를 돌려 본다.
 * 결과(추천 목록)는 표준 출력으로 남겨 보고서 "AI 적용 결과"에 옮긴다.
 */
class EvalRequestsTest {

    private fun load(): List<Pair<String, String>> =
        javaClass.classLoader!!.getResourceAsStream("eval_requests_v1.txt")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t', limit = 2).let { (e, r) -> e to r } }

    @Test fun `고정 요청은 20개`() = assertEquals(20, load().size)

    @Test fun `가드 기대 결과와 일치`() = runTest {
        val agent = ShoppingAgent(NoModelEngine, TestCatalog.items)
        val mismatches = mutableListOf<String>()
        load().forEach { (expected, request) ->
            agent.resetSession()
            val out = agent.run(request)
            val actual = if (out is ShoppingAgent.Outcome.Rejected) "REJECT" else "ACCEPT"
            println("[$actual] $request -> " + when (out) {
                is ShoppingAgent.Outcome.Rejected -> out.message
                is ShoppingAgent.Outcome.Recommended -> out.candidates.joinToString { "${it.name} x${it.quantity}" }
            })
            if (actual != expected) mismatches += "$request (기대 $expected, 실제 $actual)"
        }
        assertEquals("불일치: $mismatches", emptyList<String>(), mismatches)
    }
}
