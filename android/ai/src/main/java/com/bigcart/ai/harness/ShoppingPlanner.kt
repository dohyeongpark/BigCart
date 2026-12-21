package com.bigcart.ai.harness

/**
 * ② 장보기 계획(설계안 2-1, 2-1a). 요청 문장을 "채울 칸(슬롯)" 목록으로 바꾼다. 순수 Kotlin, 모델 호출 없음.
 *
 * 판단 순서: 제외("~빼고") → 유사("~비슷한", "~말고") → 어울림("~랑 어울리는", "~안주") → 상황 사전 → 상품 직접.
 * - 사용자가 쓴 상품 단어는 USER 슬롯. 카탈로그에 없으면 [Plan.missing] 에 넣어 "없어요" 안내.
 * - 사전이 붙인 슬롯은 EXPANDED. 카탈로그에 없으면 검색 단계에서 조용히 빠진다.
 * - 슬롯이 하나도 없으면 [Plan.isEmpty] → 하네스가 LLM 계획 1회를 시도한다.
 */
class ShoppingPlanner(private val retriever: ProductRetriever) {

    enum class Kind { OCCASION, DIRECT, SIMILAR, PAIRING, EXCLUDE_ONLY, NONE }

    data class Plan(
        val kind: Kind,
        /** 이유 문구 앞머리(예: "캠핑", "와인 안주"). */
        val title: String?,
        val slots: List<Slot>,
        val context: List<String> = emptyList(),
        /** 사용자가 직접 물었는데 카탈로그에 0건인 단어. */
        val missing: List<String> = emptyList(),
        /** 모든 슬롯에서 뺄 상품("견과류 빼고"). */
        val excludeIds: Set<Long> = emptySet(),
        /** 사용자가 직접 물었는데 매장에 없어 대신 찾은 것: (물은 단어, 대신 찾은 칸 라벨). 예) ("삼겹살", "돼지고기"). */
        val substituted: List<Pair<String, String>> = emptyList(),
    ) {
        val isEmpty get() = slots.isEmpty()
    }

    private data class Span(val start: Int, val end: Int)
    private data class Token(val text: String, val span: Span)

    fun plan(text: String): Plan {
        val tokens = TOKEN.findAll(text).map { Token(it.value, Span(it.range.first, it.range.last + 1)) }
            .filter { !it.text.first().isDigit() }.toList()
        val consumed = mutableListOf<Span>()
        fun consume(re: Regex) = re.findAll(text).forEach { consumed += Span(it.range.first, it.range.last + 1) }
        fun Token.isConsumed() = consumed.any { span.start < it.end && it.start < span.end }

        // 1) 제외: 같은 문장 조각에서 "빼고" 앞의 상품 단어
        val excludeTerms = mutableListOf<String>()
        SEGMENT.findAll(text).forEach { seg ->
            val cue = EXCLUDE_CUE.find(seg.value) ?: return@forEach
            val cueStart = seg.range.first + cue.range.first
            tokens.filter { it.span.start >= seg.range.first && it.span.end <= cueStart }.forEach { t ->
                productStem(t.text)?.let { excludeTerms += it }
                consumed += t.span
            }
            consumed += Span(cueStart, seg.range.first + cue.range.last + 1)
        }
        val excludeIds = excludeTerms.flatMap { retriever.exactMatches(it) }.map { it.id }.toSet()

        // 2) "X 말고 (다른) Y"
        MALGO.find(text)?.let { m ->
            val xTokens = tokens.filter { it.span.end <= m.range.first && !it.isConsumed() }
            val xTerms = xTokens.mapNotNull { productStem(it.text) }
            if (xTerms.isNotEmpty()) {
                val xItems = xTerms.flatMap { retriever.exactMatches(it) }
                consume(MALGO)
                xTokens.forEach { consumed += it.span }
                val rest = plan(text.substring(m.range.last + 1))
                val allExcluded = excludeIds + xItems.map { it.id }
                if (!rest.isEmpty) return rest.copy(excludeIds = rest.excludeIds + allExcluded)
                // "과일 말고 다른 거": 하네스가 직전 계획에서 X 를 빼서 다시 고른다.
                return Plan(Kind.EXCLUDE_ONLY, null, emptyList(), excludeIds = allExcluded)
            }
        }

        // 3) 유사: "X 랑 비슷한", "X 같은 거", "X 대신"
        if (SIMILAR_CUE.containsMatchIn(text)) {
            val baseTerms = tokens.filter { !it.isConsumed() && !isCueWord(it.text) }.mapNotNull { t ->
                productStem(t.text)?.takeIf { retriever.exactMatches(it).isNotEmpty() }
            }
            val base = retriever.bestMatches(baseTerms)
            if (base.isNotEmpty()) {
                val top = base.first()
                val queries = (KoreanText.rawTokens(top.name).filter { it.length >= 2 && it.none(Char::isDigit) } + top.keywords).distinct()
                // "딸기 같은 거" 는 딸기 자체도 원하는 말이라 딸기를 먼저 보여 주고 같은 카테고리로 넓힌다.
                // "비슷한 / 대신" 은 다른 상품을 원하는 말이라 기준 상품을 뺀다.
                val includeBase = LIKE_CUE.containsMatchIn(text) && !OTHER_CUE.containsMatchIn(text)
                val baseSlot = Slot(baseTerms.joinToString(" "), SlotOrigin.USER, queries = baseTerms, weight = 10)
                val slot = Slot(
                    label = "${baseTerms.joinToString(" ")} 비슷한 상품",
                    origin = SlotOrigin.USER,
                    categories = setOf(top.category),
                    queries = queries,
                    weight = 10,
                    excludeIds = base.map { it.id }.toSet(),
                )
                return Plan(Kind.SIMILAR, null, if (includeBase) listOf(baseSlot, slot) else listOf(slot), excludeIds = excludeIds)
            }
        }

        // 4) 어울림
        val slots = mutableListOf<Slot>()
        val context = mutableListOf<String>()
        val titles = mutableListOf<String>()
        var kind = Kind.NONE
        var pairingBases: List<String> = emptyList()
        val compact = KoreanText.compact(text)
        if (ShoppingDictionary.PAIRING_CUE.containsMatchIn(text)) {
            val pairing = ShoppingDictionary.pairings.firstOrNull { p -> p.bases.any { compact.contains(it) } }
            if (pairing != null) {
                kind = Kind.PAIRING
                pairingBases = pairing.bases
                titles += pairing.label + (if (KoreanText.hasFinalConsonant(pairing.label)) "이랑" else "랑") + " 어울리는"
                val baseIds = pairing.bases.flatMap { retriever.exactMatches(it) }.map { it.id }.toSet()
                val alsoBase = ALSO_BASE.containsMatchIn(text)
                if (alsoBase) {
                    pairing.bases.firstOrNull { compact.contains(it) }?.let { b ->
                        slots += Slot(b, SlotOrigin.USER, queries = listOf(b), weight = 10)
                    }
                }
                slots += pairing.slots.map { it.toSlot(excludeIds = if (alsoBase) emptySet() else baseIds) }
                consume(ShoppingDictionary.PAIRING_CUE)
                tokens.filter { t -> pairing.bases.any { b -> KoreanText.compact(t.text).startsWith(b) } }.forEach { consumed += it.span }
            }
        }

        // 5) 상황 사전
        val hits = ShoppingDictionary.occasions.filter { o ->
            (kind != Kind.PAIRING || (o.label != "안주" && o.label !in pairingBases)) && o.triggers.containsMatchIn(text)
        }
        hits.forEach { consume(it.triggers) }
        val occasions = if (hits.any { !it.generic }) hits.filter { !it.generic } else hits
        if (occasions.isNotEmpty()) {
            if (kind == Kind.NONE) kind = Kind.OCCASION
            titles += occasions.map { it.label }
            context += occasions.flatMap { it.context }
            // 여러 상황이면 가중치 순으로 섞는다. 같은 라벨은 한 번만.
            occasions.flatMap { it.slots }.sortedByDescending { it.weight }.distinctBy { it.label }
                .forEach { slots += it.toSlot() }
        }
        consume(SIMILAR_CUE)

        // 6) 상품 직접: 남은 단어 중 카탈로그에 있는 것은 USER 슬롯(맨 앞), 없는 상품 단어는 missing
        val userSlots = mutableListOf<Slot>()
        val missing = mutableListOf<String>()
        val substituted = mutableListOf<Pair<String, String>>()
        tokens.filter { !it.isConsumed() }.forEach { t ->
            val stems = KoreanText.stems(t.text)
            // "먹을" 처럼 일반 단어면 조사를 뗀 "먹" 으로 검색하지 않는다(생수 "먹는샘물"이 끼어들던 문제).
            if (stems.any { isGeneric(it) }) return@forEach
            val found = stems.firstOrNull { s ->
                (s.length >= 2 || s in ShoppingDictionary.SINGLE_CHAR_GOODS) && retriever.exactMatches(s).isNotEmpty()
            }
            if (found != null) {
                // 카테고리 이름 그대로("과일", "간편식")면 그 카테고리 상품만. 이름에 "과일"이 든 건과일이 앞서지 않게.
                val category = retriever.categories.firstOrNull { KoreanText.compact(it) == KoreanText.compact(found) }
                val slot = if (category != null) Slot(found, SlotOrigin.USER, categories = setOf(category), weight = 10)
                else Slot(found, SlotOrigin.USER, queries = listOf(found), weight = 10)
                if (userSlots.none { it.label == found }) userSlots += slot
            } else {
                val word = productStem(t.text) ?: return@forEach
                val sub = ShoppingDictionary.substitutes[word]
                    ?.takeIf { d -> retriever.searchSlot(d.toSlot(), emptyList(), null, emptySet(), 1).isNotEmpty() }
                if (sub != null) {
                    if (substituted.none { it.first == word }) substituted += word to sub.label
                    if (userSlots.none { it.label == sub.label }) userSlots += Slot(sub.label, SlotOrigin.USER, sub.categories, sub.queries, sub.weight)
                } else if (word !in missing) {
                    missing += word
                }
            }
        }
        if (userSlots.isNotEmpty() && kind == Kind.NONE) kind = Kind.DIRECT

        return Plan(
            kind = if (userSlots.isEmpty() && slots.isEmpty()) Kind.NONE else kind,
            title = titles.joinToString(" · ").ifBlank { null },
            slots = userSlots + slots,
            context = context.distinct(),
            missing = missing,
            excludeIds = excludeIds,
            substituted = substituted,
        )
    }

    /**
     * LLM 계획 결과를 슬롯으로 바꾼다. 카테고리는 실제 카탈로그에 있는 것만 남기고, 검색어는 모든 슬롯의 점수에 쓴다.
     * 카테고리가 하나도 맞지 않으면 검색어마다 슬롯을 만든다.
     */
    fun fromModelPlan(categories: List<String>, queries: List<String>, base: Plan): Plan {
        val valid = categories.filter { it in retriever.categories }.distinct().take(MAX_MODEL_SLOTS)
        val q = queries.map { it.take(20) }.filter { it.isNotBlank() }.distinct().take(MAX_MODEL_SLOTS)
        val slots = if (valid.isNotEmpty()) {
            valid.map { c -> Slot(c, SlotOrigin.EXPANDED, categories = setOf(c), weight = 1) } +
                q.map { Slot(it, SlotOrigin.EXPANDED, queries = listOf(it), weight = 1) }
        } else {
            q.map { Slot(it, SlotOrigin.EXPANDED, queries = listOf(it), weight = 1) }
        }
        return base.copy(kind = if (slots.isEmpty()) Kind.NONE else Kind.OCCASION, slots = base.slots + slots.distinctBy { it.label })
    }

    /** 상품 이름일 수 있는 형태로 줄인 단어. 일반 단어·숫자·동사 꼴이면 null. */
    internal fun productStem(token: String): String? {
        val stems = KoreanText.stems(token)
        if (stems.any { isGeneric(it) }) return null
        // 원형이 카탈로그에 있으면 원형("바나나" 를 조사 "나" 로 잘라 "바나" 로 만들지 않는다).
        val s = stems.firstOrNull { retriever.exactMatches(it).isNotEmpty() } ?: stems.last()
        if (NOT_PRODUCT.matches(s) || NOT_PRODUCT.matches(token)) return null
        if (s.length == 1 && s !in ShoppingDictionary.SINGLE_CHAR_GOODS) return null
        if (VERB_ENDING.containsMatchIn(token) && retriever.exactMatches(s).isEmpty()) return null
        if (GENERIC_PREFIX.any { s.startsWith(it) }) return null
        return s
    }

    private fun isGeneric(word: String) = word in ShoppingDictionary.GENERIC_WORDS
    private fun isCueWord(word: String) = SIMILAR_CUE.containsMatchIn(word)

    companion object {
        const val MAX_MODEL_SLOTS = 6

        private val TOKEN = Regex("""[\p{L}\p{N}]+""")
        private val SEGMENT = Regex("""[^,.!?\n]+""")
        private val EXCLUDE_CUE = Regex("""빼고|빼줘|제외|없이|안\s*들어간|들어간\s*(건|거|것)\s*(빼|말고)""")
        private val MALGO = Regex("""말고""")
        private val SIMILAR_CUE = Regex("""비슷한|비슷하게|비슷한\s*거|유사한|같은\s*(거|걸|것|종류|제품|상품)|대신""")
        private val LIKE_CUE = Regex("""같은\s*(거|걸|것|종류|제품|상품)""")
        private val OTHER_CUE = Regex("""비슷|유사|대신|다른""")
        private val ALSO_BASE = Regex("""도\s*(같이|함께|담아|넣어|추가)""")
        private val NOT_PRODUCT = Regex("""[일이삼사오육칠팔구십백천만\d,.]+(원|만원|천원|명|인|일|박|주|개월|달|개|분|인분|kg|g)?(으로|에|이|은|는|도)?""")
        /** 동사·어미 꼴(“사는데”, “중이라”, “먹었는데”, “추천하는”). 카탈로그에 맞으면 상품으로 본다. */
        private val VERB_ENDING = Regex("""(는데|인데|은데|이라|라서|해서|하고|하는|하게|해요|해줘|할게|었는데|았는데|했는데|니까|으면|면서|려고|겠어|다고|래요|줄래|줘요|어요|아요|이야|에요|예요|거든|잖아|하자|하면|싶어)$""")
        private val GENERIC_PREFIX = listOf("추천", "골라", "담아", "알려", "보여", "준비", "필요", "먹", "마시", "구매", "구입", "주문", "해먹", "만들", "굽고", "구워", "끓여", "끓일", "볶아")
    }
}
