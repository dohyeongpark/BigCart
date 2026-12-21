package com.bigcart.ai.harness

/**
 * Gemma 프롬프트 조립(설계안 2-3). 프롬프트 원문은 docs/prompts/ 에도 남긴다(제출물).
 * 모델은 두 가지 일만 한다: ① 사전에 없는 요청의 계획(카테고리 고르기) ② 후보표에서 번호·수량 고르기.
 * 상품 id·이름·가격은 모델에게 쓰게 하지 않는다(번호만 → 하네스가 id 로 바꾸고 출력 검증).
 * TODO(A01): 프롬프트 바꿀 때마다 평가 요청 20개 결과를 기록한다.
 */
object PromptBuilder {

    /** 후보표 한 행. [number] 는 1부터. */
    data class Row(val number: Int, val item: CatalogItem, val slot: Slot)

    const val SELECT_SYSTEM = """너는 창고형 매장 장보기 도우미다. 아래 후보표에서만 고른다. JSON 한 줄만 출력한다.
형식: {"pick":[[번호,수량],...],"memo":"10자 이내"}
규칙: 최대 5개. 예산 이하. 슬롯을 다양하게(같은 슬롯 2개 이하). 인원·기간에 맞게 수량. 후보표에 없는 번호는 쓰지 않는다."""

    const val PLAN_SYSTEM = """너는 장보기 계획 도우미다. 요청에 필요한 상품 카테고리를 아래 목록에서만 고르고, 검색어를 짧게 쓴다. JSON 한 줄만 출력한다.
형식: {"slots":["카테고리",...],"q":["검색어",...]}"""

    fun selectUser(request: String, constraints: Constraints, rows: List<Row>): String = buildString {
        appendLine(
            "[조건] 예산 ${constraints.budget ?: "없음"} · 기간 ${constraints.days?.let { "${it}일" } ?: "없음"} · " +
                "인원 ${constraints.people?.let { "${it}명" } ?: "없음"}",
        )
        appendLine("[후보표] 번호|이름|용량|가격|슬롯")
        rows.forEach { r ->
            appendLine("${r.number}|${r.item.name.take(30)}|${r.item.unitDesc.ifBlank { "-" }}|${r.item.price}|${r.slot.label}")
        }
        append("[요청] $request")
    }

    fun planUser(request: String, categories: Collection<String>): String = buildString {
        appendLine("[카테고리] ${categories.sorted().joinToString(", ")}")
        append("[요청] $request")
    }
}
