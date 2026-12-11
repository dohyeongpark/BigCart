package com.bigcart.ai.harness

/**
 * 규칙 기반 추천(폴백). 모델 파일이 없거나 3회 연속 형식 오류일 때 쓴다.
 * 검색 결과를 인기순으로 하나씩, 예산을 넘지 않을 때까지 담는다.
 */
object RuleBasedRecommender {

    const val REASON = "인기 상품 (규칙 기반 추천)"

    fun recommend(
        query: String,
        constraints: Constraints,
        retriever: ProductRetriever,
        catalog: Map<Long, CatalogItem>,
        maxItems: Int = 8,
    ): List<Candidate> {
        var results = retriever.search(query, maxPrice = constraints.budget, limit = 30)
        if (results.isEmpty()) {
            // 질의어로 못 찾으면 전체 인기 상품에서 고른다.
            results = catalog.values.filter { constraints.budget == null || it.price <= constraints.budget }
        }
        val sorted = results.sortedByDescending { it.popularity }
        val picked = mutableListOf<RawCandidate>()
        var sum = 0L
        for (item in sorted) {
            if (picked.size >= maxItems) break
            if (constraints.budget != null && sum + item.price > constraints.budget) continue
            picked += RawCandidate(item.id, 1, REASON)
            sum += item.price
        }
        // 같은 검증 경로를 통과시켜 결과 형태를 맞춘다.
        return OutputValidator.validate(picked, catalog, constraints.budget).candidates
    }
}
