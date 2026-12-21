package com.bigcart.ai.harness

/**
 * 규칙 기반 선택(설계안 2-1b). 모델 파일이 없거나 3회 연속 형식 오류일 때, 그리고 예산이 남을 때 "펼친 부분"을 채울 때 쓴다.
 * 슬롯 우선순위대로 슬롯당 1개씩 돌아가며(라운드 로빈) 고르고, 예산을 넘는 상품은 건너뛴다.
 * 관련 상품(슬롯 검색 결과)이 없으면 아무것도 고르지 않는다 — 전체 인기 상품으로 채우지 않는다.
 */
object RuleBasedRecommender {

    /** 슬롯과 그 슬롯의 검색 결과(점수 순). */
    data class SlotPool(val slot: Slot, val items: List<CatalogItem>)

    fun pick(
        pools: List<SlotPool>,
        budget: Int?,
        limit: Int,
        already: List<RawCandidate> = emptyList(),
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
