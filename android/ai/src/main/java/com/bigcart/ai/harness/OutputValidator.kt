package com.bigcart.ai.harness

/**
 * 출력 검증. 모델이 낸 후보를 그대로 믿지 않는다.
 * 1) 카탈로그에 없는 상품 ID 제거
 * 2) 수량이 1~MAX_QUANTITY 범위를 벗어나면 제거
 * 3) 같은 상품이 여러 번이면 첫 후보에 수량을 합친다(상한 적용)
 * 4) 이름·가격은 카탈로그 값으로 덮어쓴다 (모델이 만든 숫자는 표시하지 않는다)
 * 5) 예산을 넘으면 마지막 후보부터 제거한다
 */
object OutputValidator {

    const val MAX_QUANTITY = 20
    const val MAX_CANDIDATES = 15

    enum class DropReason { UNKNOWN_PRODUCT, INVALID_QUANTITY, OVER_BUDGET, TOO_MANY }

    data class Dropped(val productId: Long, val reason: DropReason)

    data class Result(
        val candidates: List<Candidate>,
        val dropped: List<Dropped>,
    ) {
        /** 카탈로그 가격 기준 합계(예산 비교용). 결제 금액이 아니다 — 주문 금액은 서버 quote 가 정답. */
        val estimatedTotal: Int get() = candidates.sumOf { it.unitPrice * it.quantity }
    }

    fun validate(raw: List<RawCandidate>, catalog: Map<Long, CatalogItem>, budget: Int?): Result {
        val dropped = mutableListOf<Dropped>()
        val merged = LinkedHashMap<Long, Candidate>()

        for (r in raw) {
            val item = catalog[r.productId]
            if (item == null) {
                dropped += Dropped(r.productId, DropReason.UNKNOWN_PRODUCT); continue
            }
            if (r.quantity !in 1..MAX_QUANTITY) {
                dropped += Dropped(r.productId, DropReason.INVALID_QUANTITY); continue
            }
            val existing = merged[item.id]
            merged[item.id] = if (existing == null) {
                Candidate(
                    productId = item.id,
                    name = item.name,          // 카탈로그 값으로 덮어씀
                    category = item.category,
                    unitPrice = item.price,    // 카탈로그 값으로 덮어씀
                    quantity = r.quantity,
                    reason = sanitizeReason(r.reason),
                    imageUrl = item.imageUrl,  // 카탈로그 값
                )
            } else {
                existing.copy(quantity = (existing.quantity + r.quantity).coerceAtMost(MAX_QUANTITY))
            }
        }

        val list = merged.values.toMutableList()
        while (list.size > MAX_CANDIDATES) {
            dropped += Dropped(list.removeAt(list.lastIndex).productId, DropReason.TOO_MANY)
        }
        if (budget != null) {
            while (list.isNotEmpty() && list.sumOf { it.unitPrice.toLong() * it.quantity } > budget) {
                dropped += Dropped(list.removeAt(list.lastIndex).productId, DropReason.OVER_BUDGET)
            }
        }
        return Result(list, dropped)
    }

    /** 이유 문구에 모델이 만든 숫자 금액이 섞이면 지운다(표시 금지). 길이도 자른다. */
    internal fun sanitizeReason(reason: String): String = reason
        .replace(Regex("""[\d,]+\s*(원|만\s*원|천\s*원)"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .take(60)
}
