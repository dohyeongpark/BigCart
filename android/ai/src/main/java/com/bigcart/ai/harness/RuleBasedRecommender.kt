package com.bigcart.ai.harness

/**
 * 규칙 기반 선택(설계안 2-1b). 모델 파일이 없거나 3회 연속 형식 오류일 때, 그리고 예산이 남을 때 "펼친 부분"을 채울 때 쓴다.
 * 슬롯 우선순위대로 슬롯당 1개씩 돌아가며(라운드 로빈) 고르고, 예산을 넘는 상품은 건너뛴다.
 * 관련 상품(슬롯 검색 결과)이 없으면 아무것도 고르지 않는다 — 전체 인기 상품으로 채우지 않는다.
 */
object RuleBasedRecommender {

    /** 슬롯과 그 슬롯의 검색 결과(점수 순). */
    data class SlotPool(val slot: Slot, val items: List<CatalogItem>)

    /** 예산이 빠듯해 이보다 적게 골라지면 싼 순서로 한 번 더 골라 본다. */
    const val MIN_FILL = 3

    fun pick(
        pools: List<SlotPool>,
        budget: Int?,
        limit: Int,
        already: List<RawCandidate> = emptyList(),
        catalog: Map<Long, CatalogItem>,
        reasonOf: (Slot) -> String,
    ): List<RawCandidate> {
        val primary = pickOnce(pools, budget, limit, already, catalog, reasonOf)
        // "간편식 3만원" 에 2만 5천원짜리 하나만 담기던 문제: 예산이 빠듯하면 같은 슬롯 안에서 싼 것부터 다시 골라 더 많이 담기는 쪽을 쓴다.
        if (budget == null || already.isNotEmpty() || primary.size >= minOf(MIN_FILL, limit)) return primary
        val cheap = pickOnce(pools.map { p -> p.copy(items = p.items.sortedBy { it.price }) }, budget, limit, already, catalog, reasonOf)
        return if (cheap.size > primary.size) cheap else primary
    }

    private fun pickOnce(
        pools: List<SlotPool>,
        budget: Int?,
        limit: Int,
        already: List<RawCandidate>,
        catalog: Map<Long, CatalogItem>,
        reasonOf: (Slot) -> String,
    ): List<RawCandidate> {
        val taken = already.map { it.productId }.toMutableSet()
        var sum = already.sumOf { (catalog[it.productId]?.price ?: 0).toLong() * it.quantity }
        val cursors = IntArray(pools.size)
        val out = mutableListOf<RawCandidate>()
        var progressed = true
        while (already.size + out.size < limit && progressed) {
            progressed = false
            for ((i, pool) in pools.withIndex()) {
                if (already.size + out.size >= limit) break
                while (cursors[i] < pool.items.size) {
                    val item = pool.items[cursors[i]++]
                    if (item.id in taken) continue
                    if (budget != null && sum + item.price > budget) continue
                    out += RawCandidate(item.id, 1, reasonOf(pool.slot))
                    taken += item.id
                    sum += item.price
                    progressed = true
                    break
                }
            }
        }
        return out
    }
}
