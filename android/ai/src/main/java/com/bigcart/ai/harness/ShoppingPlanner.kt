package com.bigcart.ai.harness

/**
 * ② 장보기 계획(설계안 2-1, 2-1a). 요청 문장을 "채울 칸(슬롯)" 목록으로 바꾼다. 순수 Kotlin, 모델 호출 없음.
 *
 * 판단 순서: 제외("~빼고") → 유사("~비슷한", "~같은 거") → 제철 → 어울림("~랑 어울리는", "~안주") → 상황 사전 → 상품 직접.
 * - 사용자가 쓴 상품 단어는 USER 슬롯. 카탈로그에 없으면 [Plan.missing] 에 넣어 "없어요" 안내.
 * - 사전이 붙인 슬롯은 EXPANDED. 카탈로그에 없으면 검색 단계에서 조용히 빠진다.
 * - 모델이 있으면 모델이 정리한 상품 단어를 [fromWords] 로 바꿔 먼저 쓴다. 이 규칙은 제철·"~같은 거"·제외, 그리고 모델이 없을 때 쓴다.
 */
class ShoppingPlanner(
    private val retriever: ProductRetriever,
    private val month: () -> Int = SeasonCalendar::currentMonth,
) {

    enum class Kind { OCCASION, DIRECT, SIMILAR, PAIRING, SEASON, EXCLUDE_ONLY, BASICS, NONE }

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

    /**
     * 붙여 쓴 말을 띄우고 "방어철인데" 를 정리한다. 다른 상품 단어가 있으면 배경 설명이라 빼고("방어철인데 방어 같은 거"),
     * 없으면 그 상품을 물은 것으로 본다("딸기철인데 추천해줘" → "딸기 추천해줘").
     */
    fun normalize(raw: String): String {
        val text = splitGlued(KoreanText.spaceCues(raw))
        val m = IN_SEASON.findAll(text).firstOrNull { isKnownProduct(it.groupValues[1]) } ?: return text
        val rest = text.removeRange(m.range)
        val hasOther = TOKEN.findAll(rest).any { t -> KoreanText.stems(t.value).any { !isGeneric(it) && isKnownProduct(it) } }
        return if (hasOther || SeasonCalendar.CUE.containsMatchIn(rest)) rest.trim() else text.replaceRange(m.range, m.groupValues[1])
    }

    private val goodsCache = HashMap<String, Boolean>()

    /** 상품이라고 확실히 말할 수 있는 단어(매장에 있거나, 묶음·대체·흔한 상품 사전에 있음). */
    private fun isGoods(w: String): Boolean = goodsCache.getOrPut(w) {
        inStore(w) || RelatedGoods.knows(w) || w in ShoppingDictionary.substitutes || w in ShoppingDictionary.COMMON_GOODS
    }

    private val wholeCache = HashMap<String, Boolean>()

    /** 붙여 쓴 말의 한 조각으로 봐도 되는 상품 낱말("크리스마스" 를 "크리스"(크리스프)와 "마스"(마스카르포네)로 나누지 않는다). */
    private fun isWholeGoods(w: String): Boolean = wholeCache.getOrPut(w) {
        RelatedGoods.knows(w) || w in ShoppingDictionary.substitutes || w in ShoppingDictionary.COMMON_GOODS || retriever.isWholeWord(w)
    }

    /**
     * 띄어쓰기 없이 붙여 쓴 말을 아는 낱말로 띄운다. "라면이랑김치사고싶어" → "라면이랑 김치 사고 싶어".
     * 처음부터 끝까지 상품·일반 단어·조사로 나뉠 때만 띄우고, 하나라도 모르는 조각이 있으면 그대로 둔다("새우깡" 을 "새우" 로 줄이지 않는다).
     */
    private fun splitGlued(text: String): String = GLUED.replace(text) { m ->
        val w = m.value
        if (KoreanText.stems(w).any { isGeneric(it) || isGoods(it) }) w else segment(w)?.joinToString(" ") ?: w
    }

    /** 조각 수가 가장 적게 나눈 결과. 끝까지 나누지 못하면 null. */
    private fun segment(w: String): List<String>? {
        val best = arrayOfNulls<List<String>>(w.length + 1)
        best[0] = emptyList()
        for (end in 2..w.length) for (start in 0..end - 2) {
            val from = best[start] ?: continue
            val piece = w.substring(start, end)
            // 앞 조각에 조사가 붙은 꼴("라면이랑")도 한 조각이다. 원형이 먼저다.
            if (KoreanText.stems(piece).none { it.length >= 2 && (isGeneric(it) || isWholeGoods(it)) }) continue
            val now = best[end]
            if (now == null || from.size + 1 < now.size) best[end] = from + piece
        }
        return best[w.length]
    }

    private fun isKnownProduct(w: String) =
        RelatedGoods.knows(w) || ((w.length >= 2 || w in ShoppingDictionary.SINGLE_CHAR_GOODS) && retriever.nameMatches(w).isNotEmpty())

    /** 이 단어로 뺄 상품("고기 빼고" 는 이름에 고기가 없는 등심·목심도). */
    private fun idsOf(word: String): List<Long> = if (AvoidedGoods.isKind(word)) emptyList() else // 넓은 종류는 [AvoidedGoods] 가 뺀다.
        (retriever.exactMatches(word) + RelatedGoods.types[word]?.let(::itemsOf).orEmpty()).map { it.id }

    private fun itemsOf(d: ShoppingDictionary.SlotDef) = retriever.searchSlot(d.toSlot(), limit = 50)

    /**
     * 매장에 있는 상품·분류 단어와 부탁하는 말로만 된 요청이면 그 계획, 아니면 null.
     * 뜻이 분명해서 모델이 말뜻을 읽는 단계를 건너뛴다. "땅콩 빼고", "치킨이랑 어울리는 거", "과자도" 처럼 모르는 말이 하나라도 있으면 모델이 읽는다.
     */
    fun plainAsk(raw: String): Plan? {
        val tokens = TOKEN.findAll(normalize(raw)).map { it.value }.toList()
        val (asks, goods) = tokens.partition { PLAIN_ASK.matches(it) }
        if (goods.isEmpty() || goods.size > MAX_PLAIN_GOODS) return null
        // "두부는 있어"(이미 있다), "과자도"(더해 달라), "매운 라면"(맛)은 뜻을 읽어야 한다.
        if (goods.any { t -> t.last() in "은는도" && !retriever.isWholeWord(t) || ADJECTIVE.containsMatchIn(t) && !RelatedGoods.knows(t) || KoreanText.stems(t).none { !isGeneric(it) && isWholeGoods(it) && inStore(it) } }) return null
        return plan(raw).takeIf { p ->
            p.kind in setOf(Kind.DIRECT, Kind.OCCASION) && p.missing.isEmpty() && p.substituted.isEmpty() && p.excludeIds.isEmpty() && (asks.isNotEmpty() || goods.size == 1)
        }
    }

    fun plan(raw: String): Plan {
        val text = normalize(raw)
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
        val excludeIds = excludeTerms.flatMap(::idsOf).toSet()

        // 2) "X 말고 (다른) Y"
        MALGO.find(text)?.let { m ->
            val xTokens = tokens.filter { it.span.end <= m.range.first && !it.isConsumed() }
            val xTerms = xTokens.mapNotNull { productStem(it.text) }
            if (xTerms.isNotEmpty()) {
                val xItems = xTerms.flatMap(::idsOf)
                consume(MALGO)
                xTokens.forEach { consumed += it.span }
                val rest = plan(text.substring(m.range.last + 1))
                val allExcluded = excludeIds + xItems
                if (!rest.isEmpty) return rest.copy(excludeIds = rest.excludeIds + allExcluded)
                // "과일 말고 다른 거": 하네스가 직전 계획에서 X 를 빼서 다시 고른다.
                return Plan(Kind.EXCLUDE_ONLY, null, emptyList(), excludeIds = allExcluded)
            }
        }

        // 3) 유사: "X 랑 비슷한", "X 같은 거", "X 대신". 바로 앞의 상품 단어가 기준이고, 나머지 단어는 아래 단계에서 따로 본다.
        val similarSlots = mutableListOf<Slot>()
        SIMILAR_CUE.find(text)?.let { cue ->
            val baseTokens = tokens.filter { it.span.end <= cue.range.first && !it.isConsumed() }
                .takeLastWhile { t -> !isSituation(t.text) && productStem(t.text)?.let { retriever.exactMatches(it).isNotEmpty() } == true }
            val terms = baseTokens.mapNotNull { productStem(it.text) }.distinct()
            if (terms.isNotEmpty()) {
                // "딸기 같은 거" 는 딸기 자체도 원하는 말이라 딸기를 먼저 보여 주고 비슷한 상품으로 넓힌다.
                // "비슷한 / 대신" 은 다른 상품을 원하는 말이라 기준 상품을 뺀다.
                val includeBase = LIKE_CUE.containsMatchIn(text) && !OTHER_CUE.containsMatchIn(text)
                val label = terms.joinToString(" ")
                val base = retriever.bestMatches(terms)
                val baseIds = (base + if (terms.size == 1) retriever.nameMatches(label) else emptyList()).map { it.id }.toSet()
                if (includeBase) similarSlots += terms.map(::directSlot)
                val family = terms.firstNotNullOfOrNull(RelatedGoods::familyOf)
                val typed = terms.firstNotNullOfOrNull { RelatedGoods.types[it] }
                if (family != null) {
                    similarSlots += family.slots.map { Slot("$label · ${it.label}", SlotOrigin.USER, it.categories, it.queries, 10, baseIds) }
                } else if (typed != null) {
                    similarSlots += Slot("$label 비슷한 상품", SlotOrigin.USER, typed.categories, weight = 10, excludeIds = itemsOf(typed).map { it.id }.toSet())
                } else {
                    val top = base.first()
                    val queries = (KoreanText.rawTokens(top.name).filter { it.length >= 2 && it.none(Char::isDigit) } + top.keywords).distinct()
                    similarSlots += Slot("$label 비슷한 상품", SlotOrigin.USER, setOf(top.category), queries, 10, baseIds)
                }
                baseTokens.forEach { consumed += it.span }
            }
            consumed += Span(cue.range.first, cue.range.last + 1)
        }

        var seasonExclude: Set<Long> = emptySet()
        // 3-1) 제철: 오늘의 달(또는 말한 달·계절) 재료. "제철 딸기" 처럼 상품을 직접 말하면 그 상품으로 찾는다.
        if (similarSlots.isEmpty() && SeasonCalendar.CUE.containsMatchIn(text)) {
            consume(SeasonCalendar.CUE)
            consume(SEASON_GROUP)
            val named = tokens.any { t -> !t.isConsumed() && !isSituation(t.text) && productStem(t.text)?.let(::isKnownProduct) == true }
            val notSeasonal = retriever.findByName(SeasonCalendar.NOT_SEASONAL)
            seasonExclude = notSeasonal
            if (!named) {
                val period = SeasonCalendar.periodOf(text, month())
                return Plan(
                    Kind.SEASON, period.label,
                    SeasonCalendar.slots(period, SeasonCalendar.groupsOf(text), notSeasonal), excludeIds = excludeIds,
                )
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

        // 5) 상황 사전. "카레 추천" 은 카레 상품을 원하는 말이라 재료 묶음으로 넓히지 않는다.
        val asksProduct = RECOMMEND_CUE.containsMatchIn(text) && !COOK_CUE.containsMatchIn(text)
        val hits = ShoppingDictionary.occasions.filter { o ->
            (kind != Kind.PAIRING || (o.label != "안주" && o.label !in pairingBases)) && o.triggers.findAll(text).any { m ->
                // 이미 "X 같은 거" 로 읽은 단어("샐러드 같은 거")는 상황으로 다시 보지 않는다.
                consumed.none { m.range.first < it.end && it.start <= m.range.last }
            } && !(o.dish && asksProduct)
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

        // 6) 상품 직접: 남은 단어 중 카탈로그에 있는 것은 USER 슬롯(맨 앞), 없는 상품 단어는 missing
        val userSlots = mutableListOf<Slot>()
        val missing = mutableListOf<String>()
        val substituted = mutableListOf<Pair<String, String>>()
        tokens.filter { !it.isConsumed() }.forEach { t ->
            val stems = KoreanText.stems(t.text)
            // "먹을" 처럼 일반 단어면 조사를 뗀 "먹" 으로 검색하지 않는다(생수 "먹는샘물"이 끼어들던 문제).
            if (stems.any { isGeneric(it) }) return@forEach
            val found = stems.firstOrNull { s ->
                RelatedGoods.types[s]?.let { itemsOf(it).isNotEmpty() } == true || (s.length >= 2 || s in ShoppingDictionary.SINGLE_CHAR_GOODS) && retriever.exactMatches(s).isNotEmpty()
            }
            if (found != null) {
                val direct = directSlot(found)
                // "제철 딸기" 는 수입·냉동을 뺀다. 그러면 남는 게 없는 상품(노르웨이 고등어)은 그대로 둔다.
                val seasonal = direct.copy(excludeIds = seasonExclude)
                val slot = if (seasonExclude.isNotEmpty() && retriever.searchSlot(seasonal, limit = 1).isNotEmpty()) seasonal else direct
                if (userSlots.none { it.label == found }) userSlots += slot
            } else {
                val word = productStem(t.text) ?: return@forEach
                val sub = ShoppingDictionary.substitutes[word]
                    ?.takeIf { d -> retriever.searchSlot(d.toSlot(), emptyList(), null, emptySet(), 1).isNotEmpty() }
                if (sub != null) {
                    if (substituted.none { it.first == word }) substituted += word to sub.label
                    if (userSlots.none { it.label == sub.label }) userSlots += Slot(sub.label, SlotOrigin.USER, sub.categories, sub.queries, sub.weight)
                    return@forEach
                }
                // 매장에 없으면 비슷한 상품 묶음에서 찾는다("방어" → 연어·고등어·참치).
                val family = RelatedGoods.familyOf(word)
                val related = family?.slots.orEmpty().filter { itemsOf(it).isNotEmpty() }
                if (family != null && related.isNotEmpty()) {
                    if (substituted.none { it.first == word }) substituted += word to family.label
                    related.forEach { d ->
                        if (userSlots.none { it.label == d.label }) userSlots += Slot(d.label, SlotOrigin.USER, d.categories, d.queries, d.weight)
                    }
                } else if (word !in missing && (isGoods(word) || isAskedDirectly(text, t.span.end, tokens.size))) {
                    // 상품인지 모르는 말("영화 보면서")은 "없어요" 라고 하지 않는다.
                    missing += word
                }
            }
        }
        // "고등어 추천" 처럼 맞는 상품이 한두 개뿐이면 비슷한 상품 묶음까지만 넓힌다(묶음이 없으면 채우지 않는다).
        if (kind == Kind.NONE && similarSlots.isEmpty() && seasonExclude.isEmpty() && substituted.isEmpty() && userSlots.size == 1 && RECOMMEND_CUE.containsMatchIn(text)) {
            val only = userSlots.single()
            val hits = retriever.searchSlot(only, limit = MIN_DIRECT)
            if (hits.size < MIN_DIRECT) {
                val ids = hits.map { it.id }.toSet()
                RelatedGoods.familyOf(only.label)?.slots.orEmpty().forEach { d ->
                    userSlots += Slot(d.label, SlotOrigin.USER, d.categories, d.queries, d.weight, ids)
                }
            }
        }
        if (similarSlots.isNotEmpty() && kind == Kind.NONE) kind = Kind.SIMILAR
        if (userSlots.isNotEmpty() && kind == Kind.NONE) kind = Kind.DIRECT

        return Plan(
            kind = if (similarSlots.isEmpty() && userSlots.isEmpty() && slots.isEmpty()) Kind.NONE else kind,
            title = titles.joinToString(" · ").ifBlank { null },
            slots = similarSlots + userSlots + slots,
            context = context.distinct(),
            missing = missing,
            excludeIds = excludeIds,
            substituted = substituted,
        )
    }

    /** "두리안 추천", "두리안 있어?", "두리안" 처럼 그 단어를 상품으로 물었는지. */
    private fun isAskedDirectly(text: String, end: Int, tokenCount: Int) = tokenCount == 1 || ASKED_AFTER.containsMatchIn(text.substring(end))

    /** 무엇을 원하는지 상품으로 읽지 못했을 때: 여러 종류에서 골고루. */
    fun basics(base: Plan = Plan(Kind.NONE, null, emptyList())): Plan {
        val staples = ShoppingDictionary.occasions.first { it.label == "장보기" }
        return base.copy(kind = Kind.BASICS, title = "기본 장보기", slots = staples.slots.map { it.toSlot() })
    }

    /** 카탈로그에 있는 상품 단어의 칸. 종류 이름은 정해 둔 칸, 카테고리 이름이면 그 카테고리, 나머지는 이름·태그 검색. */
    private fun directSlot(word: String): Slot {
        RelatedGoods.types[word]?.takeIf { itemsOf(it).isNotEmpty() }?.let { return Slot(word, SlotOrigin.USER, it.categories, it.queries, 10) }
        // "과일", "간편식" 이면 그 카테고리 상품만. 이름에 "과일"이 든 건과일이 앞서지 않게.
        val category = retriever.categories.firstOrNull { KoreanText.compact(it) == KoreanText.compact(word) }
        return if (category != null) Slot(word, SlotOrigin.USER, categories = setOf(category), weight = 10)
        else Slot(word, SlotOrigin.USER, queries = listOf(word), weight = 10, excludeIds = seasoningsFor(word))
    }

    /** "치킨" 의 치킨스톡, "스테이크" 의 스테이크소스처럼 그 음식에 넣는 양념. 양념을 물은 것이 아니므로 뺀다. 양념만 있으면 그대로 둔다. */
    private fun seasoningsFor(word: String): Set<Long> {
        val (seasonings, rest) = retriever.nameMatches(word).partition { item ->
            item.category == SEASONING && Regex("""[가-힣A-Za-z]+""").findAll(item.name).none { it.value.endsWith(word) }
        }
        return if (rest.isEmpty()) emptySet() else seasonings.map { it.id }.toSet()
    }

    /**
     * 모델이 정리한 상품 단어를 슬롯으로 바꾼다(2026-12-22). 모델은 매장 상품을 모르므로 카탈로그에서 다시 찾는다.
     * 없는 단어는 대체 상품, 비슷한 상품 묶음, 상황 사전 순으로 넓힌다.
     * "없어요" 안내는 고객이 직접 쓴 단어만 하고, 모델이 떠올린 단어는 조용히 뺀다.
     */
    fun fromWords(words: List<String>, request: String): Plan {
        val typed = KoreanText.compact(request)
        val slots = mutableListOf<Slot>()
        val missing = mutableListOf<String>()
        val substituted = mutableListOf<Pair<String, String>>()
        val fallback = mutableListOf<Slot>()
        words.forEach { raw ->
            val tokens = KoreanText.rawTokens(raw).map(::knownStem).filter { !isGeneric(it) }
            if (tokens.isEmpty()) return@forEach
            val word = tokens.joinToString(" ")
            // "매운 라면" 은 둘 다 맞는 상품을 찾고, 없으면 중심어인 뒤 단어("라면")부터 찾는다.
            val both = if (tokens.size > 1) tokens.map { t -> retriever.exactMatches(t).map { it.id }.toSet() }.reduce { a, b -> a intersect b } else emptySet()
            if (both.isNotEmpty()) {
                val others = tokens.flatMap { retriever.exactMatches(it) }.map { it.id }.toSet() - both
                slots += Slot(word, SlotOrigin.USER, queries = tokens, weight = 10, excludeIds = others)
                return@forEach
            }
            // "파스타면" 은 매장 상품 이름에 "파스타" 라고만 적혀 있다.
            val noodle = tokens.last().takeIf { it.length >= 4 && it.endsWith("면") }?.dropLast(1)
            val candidates = (listOf(KoreanText.compact(word)) + tokens.reversed() + listOfNotNull(noodle)).distinct()
            val found = candidates.firstOrNull(::inStore)
            if (found != null) {
                slots += directSlot(found)
                return@forEach
            }
            val asked = candidates.firstOrNull { insteadOf(it) != null }
            if (asked != null) {
                val (label, instead) = insteadOf(asked)!!
                // 고객이 말한 상품만 비슷한 것으로 바꾼다. 모델이 떠올린 상품까지 바꾸면 "국물용 멸치" 대신 갈치·연어가 나온다.
                if (asked in typed) {
                    slots += instead
                    substituted += asked to label
                } else {
                    fallback += instead
                }
                return@forEach
            }
            val occasion = ShoppingDictionary.occasions.firstOrNull { !it.generic && it.triggers.containsMatchIn(raw) }
            if (occasion != null) slots += occasion.slots.map { it.toSlot() }
            else if (KoreanText.compact(word).let { w -> w in typed && (isGoods(w) || w == typed || ASKED_AFTER.containsMatchIn(typed.substringAfter(w))) }) missing += word
        }
        if (slots.isEmpty()) slots += fallback
        return Plan(
            kind = if (slots.isEmpty()) Kind.NONE else Kind.DIRECT, title = null, slots = slots.distinctBy { it.label },
            missing = missing.distinct(), substituted = substituted.distinct(),
        )
    }

    /**
     * 모델이 "뺄 것" 으로 정리한 단어에 맞는 상품. 상품으로 읽히지 않는 말("너무 단 것")은 빈 집합이고 선택 단계의 안내로만 쓴다.
     * "닭가슴살은 질렸어" 를 모델이 앞에서 추천한 상품 이름 전체로 적으면, 고객이 말한 낱말("닭가슴살") 기준으로 모두 뺀다.
     */
    fun idsToExclude(words: List<String>, request: String): Set<Long> {
        val typed = KoreanText.compact(request)
        return words.flatMap { w ->
            val tokens = KoreanText.rawTokens(w).map(::knownStem).filter { !isGeneric(it) && inStore(it) }
            val said = tokens.filter { it in typed }
            when {
                said.isNotEmpty() -> said.flatMap(::idsOf)
                tokens.isEmpty() -> emptyList()
                else -> tokens.map { idsOf(it).toSet() }.reduce { a, b -> a intersect b }
            }
        }.toSet()
    }

    private fun knownStem(token: String) = KoreanText.stems(token).firstOrNull { inStore(it) || insteadOf(it) != null } ?: token

    private fun inStore(w: String): Boolean = RelatedGoods.types[w]?.let { itemsOf(it).isNotEmpty() } == true ||
        ((w.length >= 2 || w in ShoppingDictionary.SINGLE_CHAR_GOODS) && retriever.exactMatches(w).isNotEmpty())

    /** 매장에 없는 상품 대신 찾을 칸: (안내에 쓸 이름, 칸들). 없으면 null. */
    private fun insteadOf(word: String): Pair<String, List<Slot>>? {
        val substitute = ShoppingDictionary.substitutes[word]
        val family = RelatedGoods.familyOf(word)
        val label = substitute?.label ?: family?.label ?: return null
        val slots = (substitute?.let(::listOf) ?: family!!.slots).filter { itemsOf(it).isNotEmpty() }
            .map { Slot(it.label, SlotOrigin.USER, it.categories, it.queries, it.weight) }
        return if (slots.isEmpty()) null else label to slots
    }

    private fun isSituation(word: String) = ShoppingDictionary.occasions.any { !it.dish && it.triggers.containsMatchIn(word) && retriever.nameMatches(word).isEmpty() }

    /** 사전에도 없고 모델도 못 쓸 때: 요청 단어마다 넓게 검색하는 슬롯. */
    fun fromLooseWords(words: List<String>, base: Plan): Plan {
        val slots = words.map { it.take(20) }.filter { it.isNotBlank() }.distinct().take(MAX_LOOSE_SLOTS)
            .map { Slot(it, SlotOrigin.EXPANDED, queries = listOf(it), weight = 1) }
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
        // "시원한", "기름진" 같은 꾸미는 말은 상품이 아니다.
        if (ADJECTIVE.containsMatchIn(token) && !isKnownProduct(s) && retriever.exactMatches(s).isEmpty()) return null
        if (NOT_NOUN.containsMatchIn(token) && retriever.exactMatches(s).isEmpty()) return null
        if (GENERIC_PREFIX.any { s.startsWith(it) }) return null
        return s
    }

    /** 상품이 아닌 말. "알러지", "앨러지", "두드러기" 처럼 여러 가지로 쓰는 알레르기 말도 상품으로 읽지 않는다. */
    private fun isGeneric(word: String) = word in ShoppingDictionary.GENERIC_WORDS || AllergyGuard.CUE.containsMatchIn(word)

    companion object {
        const val MAX_LOOSE_SLOTS = 6
        /** "ㅇㅇ 추천" 에 맞는 상품이 이보다 적으면 비슷한 상품 묶음으로 넓힌다. */
        const val MIN_DIRECT = 3

        /** "방어철인데", "굴철이라". "제철" 은 앞 단어가 상품이 아니라 걸리지 않는다. */
        private val IN_SEASON = Regex("""(?<![가-힣])([가-힣]{1,5})\s?철(인데|이라서|이라|이니까|이니|이고|이면|이야|엔|에|이)?(?![가-힣])""")
        private val SEASON_GROUP = Regex("""과일|채소|야채|해산물|수산물|생선|해물""")
        private val RECOMMEND_CUE = Regex("""추천|골라|보여|알려""")
        private val COOK_CUE = Regex("""재료|만들|만드|해\s*먹|요리|굽|구워|끓|거리|준비|파티|먹고""")
        private val ADJECTIVE = Regex("""(한|진|운|은|픈|로운)$""")

        private const val MAX_PLAIN_GOODS = 4
        private val PLAIN_ASK = Regex("""(좀|종류|종류로|상품|제품|추천|추천해|추천해줘|추천해줘요|추천해주세요|추천해줄래|추천좀|골라줘|골라주세요|보여줘|보여주세요|찾아줘|찾아주세요|주세요|해줘|해주세요|사고|사고싶어|싶어|싶어요|살래|먹고|먹고싶어|필요해|필요해요|있어|있어요|있나|있나요|있니|팔아|팔아요|파나요)""")
        private const val SEASONING = "소스·조미료"
        private val GLUED = Regex("""[가-힣]{4,}""")
        private val ASKED_AFTER = Regex("""^[은는이가을를도]?\s*(좀\s*)?(추천|있|팔|파나|같은|비슷|주세요|줘|찾|사고|살|사줘|필요|담아|골라|구매|주문|먹고|해\s*먹)""")
        private val TOKEN = Regex("""[\p{L}\p{N}]+""")
        private val SEGMENT = Regex("""[^,.!?\n]+""")
        private val EXCLUDE_CUE = Regex("""빼고|빼줘|제외|없이|안\s*들어간|들어간\s*(건|거|것)\s*(빼|말고)""")
        private val MALGO = Regex("""말고""")
        private val SIMILAR_CUE = Regex("""비슷한|비슷하게|비슷한\s*거|유사한|같은(?=\s|$)|같은\s*(다른\s*)?(거|걸|것|게|종류|제품|상품)|대신""")
        private val LIKE_CUE = Regex("""같은""")
        private val OTHER_CUE = Regex("""비슷|유사|대신|다른""")
        private val ALSO_BASE = Regex("""도\s*(같이|함께|담아|넣어|추가)""")
        private val NOT_PRODUCT = Regex("""[일이삼사오육칠팔구십백천만\d,.]+(원|만원|천원|명|인|일|박|주|개월|달|개|분|인분|kg|g)?(으로|에|이|은|는|도)?""")
        /** 동사·어미 꼴(“사는데”, “중이라”, “먹었는데”, “추천하는”). 카탈로그에 맞으면 상품으로 본다. */
        private val VERB_ENDING = Regex("""(는데|인데|은데|이라|라서|해서|하고|하는|하게|해요|해줘|할게|었는데|았는데|했는데|었어|았어|했어|었다|았다|을까|할까|니까|으면|면서|려고|겠어|다고|래요|줄래|줘요|어요|아요|이야|에요|예요|거든|잖아|하자|하면|싶어)$""")
        /** "쫄깃한거", "할머니드실거", "부드러운음식" 처럼 붙여 쓴 설명. 상품 이름이 아니다. */
        private val NOT_NOUN = Regex("""(거|것|걸|음식|요리|메뉴)$""")
        private val GENERIC_PREFIX = listOf("추천", "골라", "담아", "알려", "보여", "준비", "필요", "먹", "마시", "구매", "구입", "주문", "해먹", "만들", "굽고", "구워", "끓여", "끓일", "볶아")
    }
}
