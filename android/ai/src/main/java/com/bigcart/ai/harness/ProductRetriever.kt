package com.bigcart.ai.harness

/**
 * RAG 검색: 로컬 카탈로그에서 질의어와 겹치는 상품을 찾는다. 서버 호출 없음.
 * 점수 = 이름 일치(3) + 키워드 일치(2) + 카테고리 일치(1), 동점이면 인기순.
 * TODO(A01): 필요하면 임베딩 검색으로 교체. 인터페이스(search)는 유지한다.
 */
class ProductRetriever(private val catalog: List<CatalogItem>) {

    fun search(query: String, category: String? = null, maxPrice: Int? = null, limit: Int = 10): List<CatalogItem> {
        val terms = tokenize(query)
        return catalog.asSequence()
            .filter { category.isNullOrBlank() || it.category == category }
            .filter { maxPrice == null || it.price <= maxPrice }
            .map { it to score(it, terms) }
            .filter { (_, s) -> terms.isEmpty() || s > 0 }
            .sortedWith(compareByDescending<Pair<CatalogItem, Int>> { it.second }.thenByDescending { it.first.popularity })
            .take(limit)
            .map { it.first }
            .toList()
    }

    private fun score(item: CatalogItem, terms: List<String>): Int = terms.sumOf { t ->
        var s = 0
        if (item.name.contains(t, ignoreCase = true)) s += 3
        if (item.keywords.any { it.contains(t, ignoreCase = true) || t.contains(it, ignoreCase = true) }) s += 2
        if (item.category.contains(t, ignoreCase = true)) s += 1
        s
    }

    companion object {
        private val STOP_WORDS = setOf("추천", "해줘", "주세요", "장보기", "필요해", "사야", "그리고", "좀", "용", "거")

        fun tokenize(text: String): List<String> = text
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .map { it.trim().removeSuffix("을").removeSuffix("를").removeSuffix("이").removeSuffix("가").removeSuffix("랑") }
            .filter { it.length >= 2 && it !in STOP_WORDS && !it.first().isDigit() }
            .distinct()
    }
}
