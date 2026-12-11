package com.bigcart.ai.harness

/**
 * Gemma 프롬프트 조립. 프롬프트 원문은 docs/prompts/ 에도 남긴다(제출물).
 * TODO(A01): 프롬프트 바꿀 때마다 평가 요청 20개 결과를 기록한다.
 */
object PromptBuilder {

    const val SYSTEM = """너는 창고형 매장 장보기 도우미다. 반드시 아래 도구만 JSON 한 줄로 호출한다.
{"tool":"searchProducts","args":{"query":"검색어","category":"카테고리 또는 빈 문자열","maxPrice":정수 또는 null}}
{"tool":"addCandidate","args":{"productId":정수,"qty":정수,"reason":"짧은 이유"}}
{"tool":"finish","args":{}}
규칙: 검색 결과에 있는 productId 만 쓴다. 가격을 지어내지 않는다. 예산을 넘기지 않는다. 장보기와 무관한 말은 하지 않는다."""

    fun build(
        request: String,
        constraints: Constraints,
        context: List<CatalogItem>,
        transcript: List<String>,
    ): String = buildString {
        appendLine(SYSTEM)
        appendLine()
        appendLine("[조건] 예산=${constraints.budget ?: "없음"}, 기간(일)=${constraints.days ?: "없음"}, 인원=${constraints.people ?: "없음"}")
        appendLine("[참고 상품]")
        context.forEach { appendLine("- id=${it.id} | ${it.name} | ${it.category} | ${it.price}") }
        appendLine("[요청] $request")
        transcript.forEach { appendLine(it) }
        append("[다음 도구 호출]")
    }
}
