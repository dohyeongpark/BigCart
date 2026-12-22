package com.bigcart.ai.harness

import com.bigcart.ai.harness.RuleBasedRecommender.SlotPool
import com.bigcart.ai.harness.ShoppingPlanner.Kind
import com.bigcart.ai.harness.ShoppingPlanner.Plan

/**
 * A01 하네스(설계안 v0.5 "계획 → 검색 → 1회 선택"). 처리 순서:
 * (카탈로그 동기화는 호출 전에 끝남) → ① 입력 가드 → ② 장보기 계획(사전, 못 잡으면 LLM 1회)
 * → ③ 슬롯별 하이브리드 키워드 검색 → ④ 후보표 → LLM 1회 선택(번호·수량만) → ⑤ 출력 검증
 * → (화면에서) 사용자 확인 → 후속 요청("다른 거", "더 저렴하게", "다시 추천", "과일 추가") → ⑥ 실패 시 규칙 기반.
 *
 * 추천 개수: 0~5개(관련 상품이 없을 때만 0). 예산이 남으면 최대 15개까지 채우고, 화면은 처음 [VISIBLE_COUNT]개만 보여 준다.
 * 대화 내용은 이 객체 안(기기 메모리)에만 있고 서버로 보내지 않는다.
 */
class ShoppingAgent(
    private val engine: LlmEngine,
    private val catalog: List<CatalogItem>,
    /** 오늘의 달(1~12). "제철 음식" 추천에 쓴다. 기본은 기기 날짜. */
    month: () -> Int = SeasonCalendar::currentMonth,
) {
    private val catalogById = catalog.associateBy { it.id }
    private val retriever = ProductRetriever(catalog)
    private val planner = ShoppingPlanner(retriever, month)
    private val guard = InputGuard(
        catalog.flatMap { listOf(it.name, it.category) + it.keywords }.toSet() +
            ShoppingDictionary.substitutes.keys + ShoppingDictionary.pairings.flatMap { it.bases },
        extraSignals = ShoppingDictionary.occasions.map { it.triggers } + ShoppingDictionary.PAIRING_CUE + SeasonCalendar.CUE,
    )

    // ---- 세션(기기 메모리) ----
    private var sessionConstraints = Constraints()
    private var lastPlan: Plan? = null
    /** 이번 세션에서 보여 준 상품(펼치기로 숨긴 것 포함). "다른 거" 요청 때 모두 뺀다. */
    private val shownIds = LinkedHashSet<Long>()
    private var lastBatch: Set<Long> = emptySet()

    enum class FollowUp { MORE, RETRY, CHEAPER, ADD }

    sealed interface Outcome {
        data class Rejected(val message: String) : Outcome
        data class Recommended(
            val candidates: List<Candidate>,
            val source: RecommendationSource,
            val constraints: Constraints,
            val dropped: List<OutputValidator.Dropped>,
            /** "하몽은 매장 상품에 없어요" 같은 안내. 사용자가 직접 물은 단어만. */
            val notices: List<String> = emptyList(),
            /** 후보가 0개일 때 띄울 문구. */
            val emptyMessage: String? = null,
            /** 고른 기준(슬롯 라벨, 우선순위 순). 답변 문구 "고기·채소 위주예요" 에 쓴다. */
            val basis: List<String> = emptyList(),
            /** 모델이 쓴 한두 문장 답변(ModelTextGuard 통과분). 규칙 기반이거나 걸러졌으면 null → 화면은 하네스 문구. */
            val modelMessage: String? = null,
        ) : Outcome {
            /** 카탈로그 가격 기준 합계(A01 예산 비교·표시용). 주문 금액은 서버 quote 가 정답. */
            val estimatedTotal: Int get() = candidates.sumOf { it.unitPrice * it.quantity }

            /** 예산 대비 사용률(0~100). 예산이 없으면 null. */
            val budgetUsagePercent: Int? get() = constraints.budget?.takeIf { it > 0 }?.let {
                ((estimatedTotal.toLong() * 100 + it / 2) / it).toInt().coerceIn(0, 100)
            }
        }
    }

    fun resetSession() {
        sessionConstraints = Constraints()
        lastPlan = null
        shownIds.clear()
        lastBatch = emptySet()
    }

    suspend fun run(request: String): Outcome {
        // "방어 같은 다른 거" 처럼 새 상품을 말하면 직전 추천의 "다른 거" 가 아니라 새 요청이다.
        val followUp = lastPlan?.let { last ->
            detectFollowUp(request)?.takeUnless { it in setOf(FollowUp.MORE, FollowUp.RETRY) && namesNewProduct(request, last) }
        }

        // ① 입력 가드 (후속 요청 "다른 거" 처럼 장보기 단어가 없는 짧은 말도 세션 안에서는 통과)
        val guarded = when (val g = guard.check(request, allowWithoutSignal = followUp != null, catalogHit = mentionsProduct(request))) {
            is InputGuard.Result.Rejected -> return Outcome.Rejected(g.reason.message)
            is InputGuard.Result.Accepted -> g
        }
        var constraints = sessionConstraints.mergedWith(guarded.constraints)

        // ② 계획
        val previous = lastPlan
        var exclude: Set<Long> = emptySet()
        var cheaper = false
        val plan: Plan = when (followUp) {
            FollowUp.MORE -> { exclude = shownIds.toSet(); previous!! }
            FollowUp.RETRY -> { exclude = lastBatch; shownIds.clear(); previous!! }
            FollowUp.CHEAPER -> {
                cheaper = true
                constraints = constraints.copy(budget = constraints.budget?.let { it * 8 / 10 })
                shownIds.clear()
                previous!!
            }
            FollowUp.ADD -> {
                val added = planner.plan(guarded.text)
                shownIds.clear()
                previous!!.copy(
                    slots = (added.slots + previous.slots).distinctBy { it.label },
                    missing = added.missing,
                    substituted = added.substituted,
                    excludeIds = previous.excludeIds + added.excludeIds,
                )
            }
            null -> {
                var p = planner.plan(guarded.text)
                if (p.kind == Kind.EXCLUDE_ONLY && previous != null) {
                    // "과일 말고 다른 거": 직전 계획에서 X 를 빼고, 보여 준 것도 뺀다.
                    exclude = shownIds.toSet()
                    p = previous.copy(excludeIds = previous.excludeIds + p.excludeIds)
                } else {
                    shownIds.clear()
                    if (p.isEmpty) p = planWithModel(guarded.text, p)
                }
                p
            }
        }
        sessionConstraints = constraints

        // ③ 슬롯별 검색
        val pools = retrieve(plan, constraints, exclude + plan.excludeIds, cheaper)
        if (pools.isEmpty()) {
            lastPlan = plan.copy(missing = emptyList(), substituted = emptyList())
            return Outcome.Recommended(
                candidates = emptyList(), source = RecommendationSource.RULE_BASED, constraints = constraints,
                dropped = emptyList(), notices = if (followUp == FollowUp.MORE) emptyList() else notices(plan, hasItems = false),
                emptyMessage = if (followUp == FollowUp.MORE || plan.kind == Kind.EXCLUDE_ONLY) MSG_NO_MORE else MSG_NOT_FOUND,
            )
        }

        // ④ 후보표 → 모델 선택(실패하면 규칙 기반)
        val rows = buildTable(pools)
        val reasonOf = { slot: Slot -> reason(plan, slot) }
        val modelSelection = if (engine.isAvailable()) selectWithModel(guarded.text, constraints, rows, hintOf(plan), reasonOf) else null
        val modelPicks = modelSelection?.picks
        val first = modelPicks ?: RuleBasedRecommender.pick(pools, constraints.budget, VISIBLE_COUNT, catalog = catalogById, reasonOf = reasonOf)
        // 예산이 남으면 펼친 부분을 채운다(최대 15개).
        val extra = if (constraints.budget != null) {
            RuleBasedRecommender.pick(pools, constraints.budget, OutputValidator.MAX_CANDIDATES, first, catalogById, reasonOf)
        } else {
            emptyList()
        }

        // ⑤ 출력 검증(카탈로그 값으로 덮어쓰기, 예산 초과분 제거)
        val validated = OutputValidator.validate(first + extra, catalogById, constraints.budget)
        lastPlan = plan.copy(missing = emptyList(), substituted = emptyList())
        shownIds += validated.candidates.map { it.productId }
        lastBatch = validated.candidates.map { it.productId }.toSet()
        return Outcome.Recommended(
            candidates = validated.candidates,
            source = if (modelPicks != null) RecommendationSource.MODEL else RecommendationSource.RULE_BASED,
            constraints = constraints,
            dropped = validated.dropped,
            notices = notices(plan, hasItems = validated.candidates.isNotEmpty()),
            emptyMessage = if (validated.candidates.isEmpty()) MSG_NOT_FOUND else null,
            basis = basisOf(pools, validated.candidates),
            // 매장에 없는 상품을 골랐다고 말하면("방어를 골랐어요") 버리고 하네스 문구를 쓴다.
            modelMessage = modelSelection?.message?.takeUnless { m ->
                (plan.missing + plan.substituted.map { it.first }).any { it in m } && !Regex("비슷|대신|없").containsMatchIn(m)
            },
        )
    }

    /** 요청에 상품 단어가 있는지("김치", "새우", "김"). 상품 이름만 입력해도 거절하지 않기 위해 쓴다. */
    private fun mentionsProduct(text: String): Boolean = productWords(text).isNotEmpty()

    private fun namesNewProduct(text: String, last: Plan): Boolean = productWords(text).any { w ->
        last.slots.none { s -> s.label.contains(w) || w in s.queries || w in s.categories }
    }

    private fun productWords(text: String): List<String> = KoreanText.rawTokens(planner.normalize(text)).mapNotNull { t ->
        val stems = KoreanText.stems(t)
        if (stems.any { it in ShoppingDictionary.GENERIC_WORDS }) return@mapNotNull null
        stems.firstOrNull { s ->
            (
                RelatedGoods.knows(s) || s in ShoppingDictionary.COMMON_GOODS || s in ShoppingDictionary.substitutes ||
                    ((s.length >= 2 || s in ShoppingDictionary.SINGLE_CHAR_GOODS) && retriever.exactMatches(s).isNotEmpty())
                )
        }
    }

    private fun notices(plan: Plan, hasItems: Boolean): List<String> {
        val out = mutableListOf<String>()
        if (plan.kind == Kind.SEASON) {
            out += if (hasItems) "${plan.title} 상품으로 골랐어요" else "${plan.title} 상품은 지금 매장에 없어요"
        }
        if (plan.missing.isNotEmpty()) out += "${KoreanText.topic(plan.missing.joinToString(", "))} 매장 상품에 없어요"
        plan.substituted.groupBy({ it.second }, { it.first }).forEach { (label, words) ->
            out += "${KoreanText.topic(words.joinToString(", "))} 매장 상품에 없어서 ${KoreanText.ro(label)} 골랐어요"
        }
        return out
    }

    /** 모델에게 알려 줄 고르기 기준. 후보는 이미 앱이 좁혔고, 모델은 이유·답변을 이 기준에 맞춰 쓴다. */
    private fun hintOf(plan: Plan): String? = when {
        plan.kind == Kind.SEASON -> "후보는 모두 ${plan.title} 재료다."
        plan.substituted.isNotEmpty() -> plan.substituted.joinToString(" ") { (word, label) -> "$word 상품은 매장에 없다. 대신 $label 후보에서 고른다." }
        else -> null
    }

    /** 실제로 고른 상품이 속한 슬롯 라벨(우선순위 순, 최대 3개). */
    private fun basisOf(pools: List<SlotPool>, picked: List<Candidate>): List<String> {
        val ids = picked.map { it.productId }.toSet()
        return pools.filter { p -> p.items.any { it.id in ids } }.map { it.slot.label }.distinct().take(3)
    }

    private fun reason(plan: Plan, slot: Slot): String =
        if (slot.origin == SlotOrigin.USER || plan.title == null) slot.label else "${plan.title} · ${slot.label}"

    /** 슬롯마다 검색하고, 앞 슬롯에 나온 상품은 뒤 슬롯에서 뺀다. 결과가 없는 슬롯은 조용히 뺀다. */
    private fun retrieve(plan: Plan, c: Constraints, exclude: Set<Long>, cheaper: Boolean): List<SlotPool> {
        // 예산 감안: 슬롯이 여럿이면 한 상품이 예산의 60% 를 넘지 않게(15만원에 9만원짜리 갈비 방지).
        val maxPrice = c.budget?.let { if (plan.slots.size >= 2) it * 6 / 10 else it }
        val used = HashSet<Long>()
        return plan.slots.mapNotNull { slot ->
            var items = retriever.searchSlot(slot, plan.context, maxPrice, exclude + used, POOL_SIZE)
            if (cheaper) items = items.sortedBy { it.price }
            used += items.map { it.id }
            if (items.isEmpty()) null else SlotPool(slot, items)
        }
    }

    private fun buildTable(pools: List<SlotPool>): List<PromptBuilder.Row> {
        val perSlot = (MAX_TABLE_ROWS / pools.size).coerceIn(2, 6)
        val rows = mutableListOf<PromptBuilder.Row>()
        for (p in pools) for (item in p.items.take(perSlot)) {
            if (rows.size >= MAX_TABLE_ROWS) break
            rows += PromptBuilder.Row(rows.size + 1, item, p.slot)
        }
        return rows
    }

    /** 모델 선택 결과(검증 통과분). [message] 는 ModelTextGuard 를 통과한 답변, 없으면 null. */
    private data class ModelSelection(val picks: List<RawCandidate>, val message: String?)

    /**
     * 모델은 후보표 안에서만 고르고 이유·답변을 자유롭게 쓴다. 형식 오류는 재시도,
     * 연속 [MAX_FORMAT_RETRIES]회 실패하거나 고른 게 없으면 null(규칙 기반).
     * 이유는 "슬롯 · 모델 이유"(예: "고기 · 숯불에 굽기 좋아요"), 이유가 걸러지면 하네스 문구.
     */
    private suspend fun selectWithModel(
        request: String,
        constraints: Constraints,
        rows: List<PromptBuilder.Row>,
        hint: String?,
        reasonOf: (Slot) -> String,
    ): ModelSelection? {
        val byNumber = rows.associateBy { it.number }
        val tableCatalog = rows.associate { it.item.id to it.item }
        val user = PromptBuilder.selectUser(request, constraints, rows, hint)
        repeat(MAX_FORMAT_RETRIES) {
            val output = runCatching { engine.generate(PromptBuilder.SELECT_SYSTEM, user) }.getOrElse { return null }
            val selection = try {
                ModelOutputParser.parseSelection(output)
            } catch (e: ModelFormatException) {
                return@repeat
            }
            // 후보표 밖 번호는 버린다 → 없는 상품이 끼어들 경로가 없다.
            val raw = selection.picks.mapNotNull { p ->
                byNumber[p.number]?.let { row ->
                    val why = ModelTextGuard.reason(p.reason)
                    RawCandidate(row.item.id, p.quantity, if (why != null) "${row.slot.label} · $why" else reasonOf(row.slot))
                }
            }
            val validated = OutputValidator.validate(raw, tableCatalog, constraints.budget).candidates.take(VISIBLE_COUNT)
            if (validated.isEmpty()) return null
            return ModelSelection(
                validated.map { RawCandidate(it.productId, it.quantity, it.reason) },
                ModelTextGuard.message(selection.say),
            )
        }
        return null
    }

    /** 사전에 없는 요청: LLM 계획 1회. 모델이 없거나 실패하면 요청 단어로 넓게 검색한다. */
    private suspend fun planWithModel(text: String, base: Plan): Plan {
        if (engine.isAvailable()) {
            val parsed = runCatching {
                ModelOutputParser.parsePlan(engine.generate(PromptBuilder.PLAN_SYSTEM, PromptBuilder.planUser(text, retriever.categories)))
            }.getOrNull()
            if (parsed != null) {
                val p = planner.fromModelPlan(parsed.first, parsed.second, base)
                if (!p.isEmpty) return p
            }
        }
        val words = KoreanText.tokenize(text).filter { it !in ShoppingDictionary.GENERIC_WORDS }
        return planner.fromModelPlan(emptyList(), words, base)
    }

    companion object {
        const val VISIBLE_COUNT = 5
        const val MAX_FORMAT_RETRIES = 3
        /** 모델에게 보여 줄 후보 수(10~20개). 많으면 느리고 작은 모델이 헷갈린다. */
        const val MAX_TABLE_ROWS = 20
        const val POOL_SIZE = 15
        const val PRIVACY_NOTICE = "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요"
        const val MSG_NOT_FOUND = "관련 상품을 찾지 못했어요"
        const val MSG_NO_MORE = "더 보여드릴 상품이 없어요"

        private val CHEAPER = Regex("""더\s*(저렴|싸|싼)|저렴하게|저렴한\s*(걸|거|것)|싸게|싼\s*(걸|거|것)""")
        private val RETRY = Regex("""다시\s*(추천|골라|해|뽑|찾)""")
        private val MORE = Regex("""다른\s*(거|것|걸|건|상품|제품|것도)|더\s*(보여|줘|추천|골라|있|없|찾)|^\s*(또|더)\s*$|^\s*또\b|더\s*보기""")
        private val ADD = Regex("""추가|더\s*넣|도\s*(담아|넣어|추가|줘|같이)""")

        /** 세션 안 후속 요청 판단. 순서: 더 저렴하게 → 다시 추천 → 다른 거/더 → 추가. */
        internal fun detectFollowUp(text: String): FollowUp? = when {
            CHEAPER.containsMatchIn(text) -> FollowUp.CHEAPER
            RETRY.containsMatchIn(text) -> FollowUp.RETRY
            text.contains("말고") -> null // "과일 말고 다른 거"는 계획 단계에서 처리
            MORE.containsMatchIn(text) -> FollowUp.MORE
            ADD.containsMatchIn(text) -> FollowUp.ADD
            else -> null
        }
    }
}
