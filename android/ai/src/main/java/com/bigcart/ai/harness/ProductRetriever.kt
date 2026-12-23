package com.bigcart.ai.harness

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln

/**
 * RAG 검색(키워드 하이브리드): 로컬 카탈로그에서 슬롯마다 상품을 찾는다. 서버 호출 없음.
 * 점수 = 검색어별 (이름 3 · 태그 2 · 카테고리 1.5 · 글자 2-gram 1) × IDF + 상황 태그 보너스.
 * 동의어 사전으로 검색어를 넓히고, 같은 상품의 용량만 다른 것(“우유 200ml x 24” / “x 24 x 2”)은 1개만 남긴다.
 * TODO(A01): 임베딩(옵션 C)은 같은 평가셋으로 비교한 뒤 결정(설계안 2-2).
 */
class ProductRetriever(private val catalog: List<CatalogItem>) {

    private class Indexed(val position: Int, val item: CatalogItem) {
        val name = KoreanText.compact(item.name)
        /** [name] 안에서 낱말이 시작하는 자리. */
        private val wordStarts: List<Int> = item.name.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }.let { ws ->
            ws.runningFold(0) { at, w -> at + KoreanText.compact(w).length }
        }

        /** 이름에 [v] 가 있는지. 앞 낱말 끝과 뒤 낱말 앞이 우연히 이어진 것("순수 프리미엄" 의 "수프")은 아니다. */
        fun hasWord(v: String): Boolean {
            var at = name.indexOf(v)
            while (at >= 0) {
                if (at in wordStarts || wordStarts.none { it > at && it < at + v.length }) return true
                at = name.indexOf(v, at + 1)
            }
            return false
        }
        val keywords = item.keywords.map { KoreanText.compact(it) }
        val category = KoreanText.compact(item.category)
        val nameBigrams = KoreanText.bigrams(item.name)
        /** 이름의 한글·영문 낱말("햇배", "봉지굴", "그릭요거트"). 한 글자 검색어와 "끝말 일치" 판단에 쓴다. */
        val nameWords = Regex("""[가-힣a-z]+""").findAll(item.name.lowercase()).map { it.value }.toList()
        /** 용량·숫자·영문을 뺀 이름. 같은 상품의 다른 용량을 묶는다. */
        val lineKey = item.name.replace(Regex("""[0-9A-Za-z.,()/&+%~\-]|팩|개입|개|입|구"""), "").let(KoreanText::compact)
    }

    private val index = catalog.mapIndexed(::Indexed)
    /** 검색어별 상품 점수([Indexed.position] 순). 한 요청에서 같은 검색어를 여러 번 보므로 한 번만 계산한다. */
    private val exactScores = ConcurrentHashMap<String, DoubleArray>()
    private val fuzzyScores = ConcurrentHashMap<String, DoubleArray>()

    val categories: Set<String> = catalog.map { it.category }.toSet()

    /** 검색어 하나(+동의어)의 정확 일치 점수. 2-gram 은 [fuzzy] 일 때만. */
    private fun rawScore(ix: Indexed, term: String, fuzzy: Boolean): Double =
        (if (fuzzy) fuzzyScores else exactScores).getOrPut(term) {
            val variants = variants(term).map { it to KoreanText.bigrams(it) }
            DoubleArray(index.size) { score(index[it], variants, fuzzy) }
        }[ix.position]

    private fun score(ix: Indexed, variants: List<Pair<String, Set<String>>>, fuzzy: Boolean): Double {
        var best = 0.0
        for ((v, bg) in variants) {
            var s = 0.0
            // 한국어 합성어는 뒤가 중심어라 "햇사과"·"그릭요거트" 는 사과·요거트이고 "사과식초"·"버터크라상" 은 아니다.
            val head = ix.nameWords.any { it == v || it.endsWith(v) }
            if (v.length == 1) {
                // 한 글자(김·굴·배·꿀)는 낱말 끝이 맞을 때만. "김" 으로 "김치", "굴" 로 "굴소스" 를 찾지 않는다.
                if (head) s = maxOf(s, 3.5)
                if (ix.keywords.any { it == v }) s = maxOf(s, 2.0)
                if (ix.category == v) s = maxOf(s, 1.5)
            } else {
                if (head) s = maxOf(s, 3.5) else if (ix.hasWord(v) && !isBrandPiece(ix, v)) s = maxOf(s, 3.0)
                if (ix.keywords.any { it == v || it.contains(v) }) s = maxOf(s, 2.0)
                if (ix.category.contains(v)) s = maxOf(s, 1.5)
            }
            if (s == 0.0 && fuzzy && v.length >= 3) {
                if (bg.isNotEmpty() && bg.count { it in ix.nameBigrams } * 3 >= bg.size * 2) s = 1.0
            }
            best = maxOf(best, s)
        }
        return best
    }

    /** 두 글자가 생활용품 이름 가운데에 우연히 든 것("수프림소프트 화장지" 의 "수프"). */
    private fun isBrandPiece(ix: Indexed, v: String) = v.length == 2 && ix.item.category == HOUSEHOLD

    private fun variants(term: String): List<String> {
        val c = KoreanText.compact(term)
        if (c.isEmpty()) return emptyList()
        return (listOf(c) + ShoppingDictionary.synonyms[c].orEmpty().map(KoreanText::compact)).distinct()
    }

    private fun idf(term: String): Double {
        val df = index.count { rawScore(it, term, fuzzy = false) > 0 }
        return ln(1.0 + catalog.size.toDouble() / (1 + df))
    }

    private fun termScore(ix: Indexed, term: String): Double {
        val s = rawScore(ix, term, fuzzy = true)
        return if (s == 0.0) 0.0 else s * idf(term)
    }

    /** 이 단어(동의어 포함)가 정확히 맞는 상품. 요청 단어가 카탈로그에 있는지 볼 때 쓴다. */
    fun exactMatches(term: String): List<CatalogItem> = index.filter { rawScore(it, term, fuzzy = false) > 0 }.map { it.item }

    /** 온전한 낱말로 맞는지. "크리스" 가 "크리스프" 에 든 것처럼 낱말 앞부분만 맞는 것은 아니다. 붙여 쓴 말을 나눌 때 쓴다. */
    fun isWholeWord(term: String): Boolean = wholeWords.getOrPut(term) { findWholeWord(term) }
    private val wholeWords = ConcurrentHashMap<String, Boolean>()

    private fun findWholeWord(term: String): Boolean = variants(term).any { v ->
        index.any { ix -> ix.category.split("·").any { it == v } || ix.category == v || ix.keywords.any { it == v } || (!isBrandPiece(ix, v) && ix.nameWords.any { it == v || (v.length >= 2 && it.endsWith(v)) }) }
    }

    fun findByName(pattern: Regex): Set<Long> = catalog.filter { pattern.containsMatchIn(it.name) }.map { it.id }.toSet()

    /** 이름에 이 단어가 들어 있는 상품. */
    fun nameMatches(term: String): List<CatalogItem> = index.filter { rawScore(it, term, fuzzy = false) >= 3.0 }.map { it.item }

    /** 여러 단어로 같이 찾았을 때 점수가 가장 높은 상품들(유사 추천의 기준 상품). */
    fun bestMatches(terms: List<String>): List<CatalogItem> {
        val scored = index.map { ix -> ix to terms.sumOf { termScore(ix, it) } }.filter { it.second > 0 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second >= top - 1e-9 }.map { it.first.item }
    }

    /**
     * 슬롯 하나 검색. 카테고리가 있으면 그 안에서만, 검색어가 있으면 하나 이상 맞아야 한다.
     * [context] 는 상황 태그(예: 캠핑)로, 같은 카테고리 안에서 순위만 올린다.
     */
    fun searchSlot(
        slot: Slot,
        context: List<String> = emptyList(),
        maxPrice: Int? = null,
        exclude: Set<Long> = emptySet(),
        limit: Int = 5,
    ): List<CatalogItem> {
        val ctx = context.map(KoreanText::compact)
        // 사용자가 직접 쓴 상품 단어("두부")는 이름·태그가 맞는 상품이 있으면 카테고리만 맞는 상품(김치)은 뺀다.
        val strict = slot.origin == SlotOrigin.USER && slot.categories.isEmpty() && slot.queries.isNotEmpty() &&
            index.any { ix -> slot.queries.any { rawScore(ix, it, fuzzy = false) >= 2.0 } }
        val matched = if (strict) index.filter { ix -> slot.queries.any { rawScore(ix, it, fuzzy = false) >= 2.0 } } else emptyList()
        val foodOnly = matched.any { it.item.category != HOUSEHOLD }
        // 이름이 맞는 상품이 많이 모인 카테고리를 앞에 둔다("치즈" 는 치즈 파스타보다 치즈, "새우" 는 새우 완탕보다 새우).
        val heads = matched.filter { ix -> slot.queries.any { rawScore(ix, it, fuzzy = false) >= HEAD } }
        val foodHead = heads.any { it.item.category != HOUSEHOLD }
        val share = heads.groupingBy { it.item.category }.eachCount().mapValues { it.value.toDouble() / heads.size }
        val shareWeight = if (heads.isEmpty()) 0.0 else slot.queries.maxOf(::idf)
        return index.asSequence()
            .filter { ix -> !strict || slot.queries.any { rawScore(ix, it, fuzzy = false) >= 2.0 } }
            // "레몬" 에 레몬향 세제가 섞이지 않게: 먹거리가 맞으면 생활용품은 이름 끝이 맞을 때만, 먹거리 이름 끝이 맞으면 모두 뺀다.
            .filter { ix -> ix.item.category != HOUSEHOLD || !foodHead }
            .filter { ix -> !foodOnly || ix.item.category != HOUSEHOLD || slot.queries.any { rawScore(ix, it, fuzzy = false) >= HEAD } }
            .filter { slot.categories.isEmpty() || it.item.category in slot.categories }
            .filter { it.item.id !in exclude && it.item.id !in slot.excludeIds }
            .filter { maxPrice == null || it.item.price <= maxPrice }
            .mapNotNull { ix ->
                val q = slot.queries.sumOf { termScore(ix, it) }
                if (slot.queries.isNotEmpty() && q == 0.0) return@mapNotNull null
                if (slot.queries.isEmpty() && slot.categories.isEmpty()) return@mapNotNull null
                val c = 0.5 * ctx.count { t -> ix.keywords.any { it == t } }
                val pop = ln(1.0 + ix.item.popularity.coerceAtLeast(0)) * 0.1
                ix to (q + c + pop + (share[ix.item.category] ?: 0.0) * shareWeight)
            }
            .sortedWith(compareByDescending<Pair<Indexed, Double>> { it.second }.thenBy { it.first.item.price }.thenBy { it.first.item.id })
            .let(::diversify)
            .take(limit)
            .map { it.item }
            .toList()
    }

    /** 자유 문장 검색(LLM 계획도 없을 때의 마지막 수단). */
    fun search(query: String, category: String? = null, maxPrice: Int? = null, limit: Int = 10): List<CatalogItem> {
        val terms = KoreanText.tokenize(query)
        if (terms.isEmpty()) return emptyList()
        return searchSlot(
            Slot(query, SlotOrigin.EXPANDED, categories = setOfNotNull(category?.takeIf { it.isNotBlank() }), queries = terms),
            maxPrice = maxPrice, limit = limit,
        )
    }

    private fun diversify(seq: Sequence<Pair<Indexed, Double>>): Sequence<Indexed> = sequence {
        val seen = HashSet<String>()
        for ((ix, _) in seq) if (seen.add(ix.lineKey.ifEmpty { ix.name })) yield(ix)
    }

    companion object {
        private const val HOUSEHOLD = "생활용품"
        /** 이름의 낱말 끝이 맞은 점수. */
        private const val HEAD = 3.5

        /** 입력 가드 어휘용(이전 API 유지). */
        fun tokenize(text: String): List<String> = KoreanText.tokenize(text)
    }
}
