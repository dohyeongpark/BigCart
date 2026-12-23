package com.bigcart.ai.harness

import com.bigcart.ai.harness.ModelOutputParser.Intent
import com.bigcart.ai.harness.ModelOutputParser.Understanding
import com.bigcart.ai.harness.RuleBasedRecommender.SlotPool
import com.bigcart.ai.harness.ShoppingPlanner.Kind
import com.bigcart.ai.harness.ShoppingPlanner.Plan

/**
 * A01 하네스(v0.6 "의도 파악 → 검색 → 1회 선택"). 처리 순서:
 * (카탈로그 동기화는 호출 전에 끝남) → ① 입력 가드 → ② LLM 1회로 의도·찾을 상품 정리(못 하면 규칙 사전)
 * → 잡담·질문이면 검사한 답변으로 끝, 추천이면 ③ 슬롯별 하이브리드 키워드 검색 → ④ 후보표 → LLM 1회 선택 → ⑤ 출력 검증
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
    /** 모델이 고르기 시작할 때 찾아 둔 종류("과자", "과일")를 알린다. 기다리는 동안 화면에 보여 준다. */
    var onSearched: (List<String>) -> Unit = {}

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
    /** 직전에 보여 준 상품(펼치기 전)의 금액. "더 저렴하게" 는 이보다 싸야 한다. */
    private var lastTotal = 0
    /** 고객이 말한 알레르기. 대화를 새로 시작할 때까지 모든 추천에 지킨다. */
    private var allergens: Set<String> = emptySet()
    /** "고기는 빼고" 처럼 피한다고 한 종류. 다시 찾거나 새 대화를 시작할 때까지 기억한다. */
    private var avoided = AvoidedGoods.Said()
    private val avoidedIds: Set<Long> get() = if (avoided.avoided.isEmpty()) emptySet() else catalog.filter { AvoidedGoods.isAvoided(it, avoided) }.map { it.id }.toSet()
    /** 이 상품 낱말이 고객이 말한 알레르기 재료인지. */
    internal fun avoids(word: String): Boolean = AllergyGuard.isAllergen(word, allergens)
    /** 무엇에 알레르기가 있는지 되물은 상태. [request] 는 답을 들은 뒤 이어서 할 부탁, [tries] 는 되물은 횟수. */
    private data class AllergyQuestion(val request: String?, val tries: Int)
    private var allergyQuestion: AllergyQuestion? = null
    private var allergyNoticed = false
    /** 바로 앞에서 필요한 것을 되물었는지. 다음 말은 그 답이라 앞말과 함께 모델이 읽고, 같은 질문을 거듭하지 않는다. */
    private var askedBack = false
    /** 이 대화에서 모델이 말뜻을 읽은 적이 있는지([understood] 는 이번 말). */
    private var talked = false
    private var understood = false
    private val riskyIds: Set<Long> get() = if (allergens.isEmpty()) emptySet() else catalog.filter { AllergyGuard.isRisky(it, allergens) }.map { it.id }.toSet()

    /** 최근 대화 (고객 말, 답). 모델이 "그거", "아까 거" 를 알아듣게 넣는다. */
    private val turns = mutableListOf<Pair<String, String>>()

    enum class FollowUp { MORE, RETRY, CHEAPER, ADD }

    sealed interface Outcome {
        data class Rejected(val message: String) : Outcome
        /** 상품 추천 없이 말로만 답함(잡담, 질문, 되묻기). 화면의 추천 목록은 그대로 둔다. */
        data class Reply(val message: String) : Outcome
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
            /** 질문에 대한 답("라면은 매장에 있어요."). 있으면 "N개를 골랐어요" 대신 이 문장을 쓴다. */
            val answer: String? = null,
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
        allergens = emptySet()
        avoided = AvoidedGoods.Said()
        allergyQuestion = null
        allergyNoticed = false
        askedBack = false
        talked = false
        allergyUnknown = false
        turns.clear()
    }

    suspend fun run(request: String): Outcome {
        askingBack = false
        understood = false
        val outcome = respondSafely(request)
        askedBack = askingBack
        if (understood) talked = true
        remember(request, outcome)
        return outcome
    }

    /** 반려동물 상품은 상품 목록만 보고 답하고, 나머지는 [respond]. 모델이 없으면 알레르기 대화를 앱이 이어 간다. */
    private suspend fun respondSafely(request: String): Outcome {
        (guard.check(request, allowWithoutSignal = true) as? InputGuard.Result.Rejected)?.let { return Outcome.Rejected(it.reason.message) }
        avoided = AvoidedGoods.merge(avoided, AvoidedGoods.read(request))
        if (PET.containsMatchIn(request) || PET_ALLERGY.containsMatchIn(request) && AllergyGuard.mentions(request)) return petGoods(request)
        // 모델이 있으면 모델이 앞 대화를 읽고 되물을지 정한다. 없을 때만 앱이 정해 둔 질문으로 이어 간다.
        val outcome = (if (engine.isAvailable()) null else talkAllergy(request)) ?: respond(request)
        return if (outcome is Outcome.Recommended && HEALTH.containsMatchIn(request)) outcome.copy(notices = listOf(NOTICE_HEALTH) + outcome.notices) else outcome
    }

    /**
     * 모델이 없을 때의 알레르기 대화. 재료를 말하지 않았으면 되묻고, 다음 말을 그 답으로 읽어 새 대화를 시작할 때까지 기억한다.
     * 되묻기 전에 한 부탁("알러지 있는데 간식 추천해줘")은 답을 들은 뒤 이어서 한다. 알레르기와 상관없는 말이면 null.
     */
    private suspend fun talkAllergy(request: String): Outcome? {
        val waiting = allergyQuestion
        allergyQuestion = null
        val mentioned = AllergyGuard.mentions(request)
        val asksGoods = ASK_CUE.containsMatchIn(request) || STOCK_CUE.containsMatchIn(request) && '?' in request ||
            waiting != null && !mentioned && BUY_CUE.containsMatchIn(request)
        val said = AllergyGuard.read(request, answering = waiting != null && !asksGoods, ::isFoodWord)
        if (RECALL.containsMatchIn(request) && AllergyGuard.CUE.containsMatchIn(request) && said.added.isEmpty() && allergens.isNotEmpty()) {
            return Outcome.Reply("${allergens.joinToString(", ")} 알레르기가 있다고 하셨어요. 들어 있을 만한 상품은 빼고 찾고 있어요.")
        }
        val before = allergens
        allergens = if (said.none) emptySet() else allergens - said.removed + said.added
        if (allergens != before) allergyNoticed = false

        if (said.added.isNotEmpty()) {
            if (!AllergyGuard.onlyTells(request, said.added)) return if (waiting?.request != null && !asksGoods) respond("${waiting.request} $request") else null
            waiting?.request?.let { return respond(it) }
            val last = lastPlan
            // 이미 보여 준 추천에 그 재료가 든 상품이 있으면 그대로 두지 않고 다시 고른다.
            if (last != null && lastBatch.any { it in riskyIds }) {
                shownIds.clear()
                return recommend(request, last, sessionConstraints, emptySet(), cheaper = false, more = false, hint = hintOf(last))
            }
            return Outcome.Reply(AllergyGuard.remembered(allergens))
        }
        if (said.none || said.removed.isNotEmpty() || waiting != null && NOTHING.containsMatchIn(request)) {
            waiting?.request?.let { return respond(it) }
            if (asksGoods) return null
            return Outcome.Reply(if (allergens.isEmpty()) MSG_NO_ALLERGY else AllergyGuard.remembered(allergens))
        }
        if (waiting != null && NOT_SURE.containsMatchIn(request)) return Outcome.Reply(MSG_ALLERGY_NOT_SURE)
        if (mentioned) {
            // 앞에서 들은 알레르기를 다시 말한 것이면 되묻지 않는다.
            if (allergens.isNotEmpty() && !MORE_ALLERGY.containsMatchIn(request)) return null
            val wish = request.takeUnless { AllergyGuard.onlyTells(it, emptySet()) || AllergyGuard.NOT_FOOD.containsMatchIn(it) && !asksGoods } ?: waiting?.request
            return askAllergy(if (AllergyGuard.NOT_FOOD.containsMatchIn(request)) MSG_ASK_FOOD_ALLERGY else MSG_ASK_ALLERGY, wish, waiting)
        }
        if (waiting == null) return null
        if (!asksGoods && waiting.tries < MAX_ALLERGY_TRIES && productWords(request).isEmpty()) return askAllergy(MSG_ASK_ALLERGY_AGAIN, waiting.request, waiting)
        // 답하지 않고 다른 것을 찾는다. 막지 않되 아직 빼지 못했다고 알리고, 답을 들으면 이 부탁을 다시 한다.
        val outcome = respond(request)
        if (outcome !is Outcome.Recommended || waiting.tries >= MAX_ALLERGY_TRIES) return outcome
        allergyQuestion = AllergyQuestion(request, MAX_ALLERGY_TRIES)
        return outcome.copy(notices = listOf(NOTICE_ALLERGY_UNKNOWN) + outcome.notices)
    }

    private fun askAllergy(message: String, request: String?, waiting: AllergyQuestion?): Outcome {
        allergyQuestion = AllergyQuestion(request, (waiting?.tries ?: 0) + 1)
        return Outcome.Reply(message)
    }

    /** "강아지 간식 있어?": 상품 목록에 있으면 보여 주고, 없으면 없다고 답한다. 사람 간식을 대신 권하지 않는다. */
    private fun petGoods(request: String): Outcome {
        val cat = CAT.containsMatchIn(request)
        val goods = PET_GOODS.find(request)?.value
        val label = "${if (cat) "고양이" else if (DOG.containsMatchIn(request)) "강아지" else "반려동물"} ${goods ?: "용품"}"
        val items = catalog.filter { item ->
            val text = (listOf(item.name, item.category) + item.keywords).joinToString(" ")
            val forCat = CAT_ITEM.containsMatchIn(text)
            val forDog = DOG_ITEM.containsMatchIn(text)
            val fits = if (cat) forCat || PET_ITEM.containsMatchIn(text) && !forDog else forDog || PET_ITEM.containsMatchIn(text) && !forCat
            fits && (goods == null || goods == "용품" || goods in text || goods == "간식" && PET_SNACK.containsMatchIn(text))
        }.filter { it.id !in riskyIds }
        if (items.isEmpty()) return Outcome.Reply("${KoreanText.topic(label)} 매장 상품에 없어요.")
        val plan = Plan(Kind.DIRECT, null, listOf(Slot(label, SlotOrigin.USER, weight = 10)))
        val pools = listOf(SlotPool(plan.slots.single(), items))
        shownIds.clear()
        val picks = RuleBasedRecommender.pick(pools, sessionConstraints.budget, VISIBLE_COUNT, catalog = catalogById, reasonOf = { reason(plan, it) })
        return finish(plan, sessionConstraints, pools, picks, RecommendationSource.RULE_BASED, message = null, answer = "${KoreanText.topic(label)} 매장에 있어요.")
    }

    private fun isFoodWord(w: String) = RelatedGoods.knows(w) || w in ShoppingDictionary.COMMON_GOODS || w in ShoppingDictionary.substitutes || w in FOODS

    /**
     * 모델이 있으면 말뜻부터 모델이 읽는다(정해 둔 표현이 아니어도 된다). 모델이 없거나 형식을 계속 틀리면 규칙으로 읽는다.
     * "다른 거", "더 저렴하게" 처럼 뜻이 분명한 짧은 후속 요청은 기다리지 않게 규칙으로 바로 처리한다.
     */
    private suspend fun respond(request: String): Outcome {
        if (!isPlainFollowUp(request) && engine.isAvailable()) {
            // 길이·주입 검사는 모델에 넣기 전에 한다. 장보기와 상관있는지는 모델이 문맥으로 판단한다(intent off).
            val guarded = when (val g = guard.check(request, allowWithoutSignal = true)) {
                is InputGuard.Result.Rejected -> return Outcome.Rejected(g.reason.message)
                is InputGuard.Result.Accepted -> g
            }
            quickAnswer(guarded)?.let { return it }
            understand(guarded.text)?.let { read ->
                val u = keepAllergy(read, guarded.text)
                // "땅콩 없는 걸" 의 땅콩을 찾을 상품으로 적어도 찾지 않는다.
                return withAllergyCheck(respondTo(u.copy(find = u.find.filterNot { AllergyGuard.isAllergen(it, allergens) }), guarded), guarded)
            }
            // 모델이 형식을 계속 틀렸다. 알레르기만은 놓치지 않게 앱이 읽는다.
            talkAllergy(request)?.let { return it }
        }
        return respondByRules(request)
    }

    /** 모델이 읽어 낸 알레르기를 기억한다. 모델이 빠뜨려도 고객이 "땅콩 알러지" 라고 분명히 말한 것은 앱이 한 번 더 읽는다. */
    private fun keepAllergy(u: Understanding, text: String): Understanding {
        val fromModel = AllergyGuard.labelsOf(u.allergy)
        // 재료를 물은 뒤의 답("새우요")을 모델이 적지 않았으면 앱이 읽는다.
        val said = AllergyGuard.read(text, fromModel.isEmpty() && answersAllergy(text), ::isFoodWord)
        val before = allergens
        // 지우는 것은 고객이 "없어요" 라고 분명히 말했을 때만 한다. 모델이 잘못 읽어 빠지면 위험하다.
        allergens = (if (said.none) emptySet() else allergens) + fromModel + said.added - said.removed
        if (allergens != before) allergyNoticed = false
        learnedAllergy = (allergens - before).isNotEmpty()
        allergyUnknown = when {
            said.none || fromModel.isNotEmpty() || said.added.isNotEmpty() -> false
            AllergyGuard.mentions(text) && allergens.isEmpty() && !AllergyGuard.NOT_FOOD.containsMatchIn(text) -> true
            else -> allergyUnknown
        }
        return u
    }
    /** 재료를 물은 뒤의 답인지. */
    private fun answersAllergy(text: String) = allergyUnknown && askedBack && !ASK_CUE.containsMatchIn(text) && !BUY_CUE.containsMatchIn(text)

    /** 알레르기가 있다는데 무엇인지 아직 듣지 못했다. */
    private var allergyUnknown = false
    /** 이번 말에서 새 알레르기를 들었는지. */
    private var learnedAllergy = false

    /** 모델의 답과 상관없이 앱이 지키는 것: 화면에 남은 위험한 상품은 바꾸고, 재료를 모른 채 추천하면 그렇다고 알린다. */
    private suspend fun withAllergyCheck(outcome: Outcome, guarded: InputGuard.Result.Accepted): Outcome = when {
        outcome is Outcome.Reply && lastPlan != null && lastBatch.any { it in riskyIds } -> {
            shownIds.clear()
            recommend(guarded.text, lastPlan!!, sessionConstraints, emptySet(), cheaper = false, more = false, hint = hintOf(lastPlan!!))
        }
        outcome is Outcome.Recommended && allergyUnknown && outcome.candidates.isNotEmpty() ->
            outcome.copy(notices = listOf(NOTICE_ALLERGY_UNKNOWN) + outcome.notices)
        else -> outcome
    }

    /** "라면이랑 김치 추천해줘", "휴지 있어?" 처럼 뜻이 분명하면 말뜻 파악을 건너뛴다. 추천은 좁혀 둔 후보에서 모델이 고른다. */
    private suspend fun quickAnswer(guarded: InputGuard.Result.Accepted): Outcome? {
        val text = guarded.text
        if (HEALTH.containsMatchIn(text)) return null
        val plan = planner.plainAsk(text) ?: return null
        if (plan.slots.any { AllergyGuard.isAllergen(it.label, allergens) }) return null
        // 모델이 읽은 대화가 있으면 이어지는 말이다. 상품 단어뿐이어도 앞에서 한 말과 함께 모델이 읽는다.
        if (talked) return null
        if (STOCK_CUE.containsMatchIn(text)) {
            // 추천을 본 뒤의 "두부 있어" 는 집에 있다는 말일 수 있다.
            if (lastPlan != null && '?' !in text) return null
            return if (plan.kind == Kind.DIRECT) answerQuestion(Understanding(Intent.QUESTION, find = plan.slots.map { it.label }), guarded) else null
        }
        // 앞 추천에 이어 "과일" 이라고만 하면 더해 달라는 말인지 새로 찾는 말인지 모델이 읽는다.
        if (lastPlan != null && !ASK_CUE.containsMatchIn(text)) return null
        shownIds.clear()
        return recommend(text, plan, sessionConstraints.mergedWith(guarded.constraints), emptySet(), cheaper = false, more = false, hint = hintOf(plan))
    }

    private suspend fun understand(text: String): Understanding? {
        val user = PromptBuilder.understandUser(text, turns.toList(), shownNow(), memory(allergens + AllergyGuard.read(text, answersAllergy(text), ::isFoodWord).added))
        repeat(MAX_UNDERSTAND_TRIES) { i ->
            val output = runCatching {
                engine.generate(PromptBuilder.UNDERSTAND_SYSTEM, if (i == 0) user else user + PromptBuilder.FORMAT_REMINDER)
            }.getOrElse { return null }
            try {
                return ModelOutputParser.parseUnderstanding(output).also { understood = true }
            } catch (e: ModelFormatException) {
                // 한 번 더 묻고, 그래도 틀리면 규칙으로 간다.
            }
        }
        return null
    }

    /** 앞 대화가 길어져 잘려도 모델이 알고 있어야 하는 것. */
    private fun memory(known: Set<String>): String? = listOfNotNull(
        known.takeIf { it.isNotEmpty() }?.let { "알레르기 ${it.joinToString(", ")}" },
        avoided.avoided.takeIf { it.isNotEmpty() }?.let { "빼기로 한 것 ${it.joinToString(", ")}" },
        sessionConstraints.budget?.let { "예산 ${it}원" },
        sessionConstraints.people?.let { "${it}명" },
        sessionConstraints.days?.let { "${it}일" },
    ).joinToString(" · ").ifEmpty { null }

    private suspend fun respondTo(u: Understanding, guarded: InputGuard.Result.Accepted): Outcome {
        val text = guarded.text
        val rule = planner.plan(text)
        // 고객이 상품을 대고 "추천해줘" 라고 했거나 제철을 물었으면, 모델이 잡담으로 읽었어도 추천한다.
        val asksClearly = rule.kind == Kind.SEASON || (AllergyGuard.mentions(text) && ASK_CUE.containsMatchIn(text)) || (!rule.isEmpty && ASK_CUE.containsMatchIn(text))
        return when {
            u.intent == Intent.OFF && !asksClearly -> Outcome.Rejected(InputGuard.Reason.OFF_TOPIC.message)
            learnedAllergy && u.find.isEmpty() && u.intent in setOf(Intent.ASK, Intent.CHAT) && !asksClearly ->
                Outcome.Reply(safeReply(u.say, text)?.takeUnless(ASKS_KNOWN_ALLERGY::containsMatchIn) ?: AllergyGuard.remembered(allergens))
            // 잡담으로 읽고도 찾을 상품을 적었으면("자취 시작했는데 뭐부터 사지") 되묻지 않고 추천한다.
            u.intent == Intent.CHAT && !asksClearly && planner.fromWords(u.find, text).isEmpty ->
                Outcome.Reply(safeReply(u.say, text) ?: if (allergens.isNotEmpty() && AllergyGuard.labelsOf(u.allergy).isNotEmpty()) AllergyGuard.remembered(allergens) else MSG_CHAT)
            // 되물을지는 모델이 정한다. 다만 같은 것을 거듭 묻거나, 상품을 댔는데 또 묻지는 않게 한다.
            // recommend 라고 쓰고도 찾을 상품 없이 되묻는 말을 적었으면 되묻기로 본다.
            allergyUnknown && !askedBack && u.find.isEmpty() && u.say?.contains('?') == true -> askBack(safeReply(u.say, text) ?: MSG_ASK_ALLERGY)
            u.intent == Intent.RECOMMEND && !asksClearly && !askedBack && u.find.isEmpty() && u.say?.contains('?') == true -> askBack(safeReply(u.say, text))
            u.intent == Intent.ASK && allergyUnknown && !askedBack -> askBack(safeReply(u.say, text) ?: MSG_ASK_ALLERGY)
            u.intent == Intent.ASK && !asksClearly && !askedBack && planner.fromWords(u.find, text).isEmpty -> askBack(safeReply(u.say, text))
            // "고기" 처럼 상품만 말한 것을 모델이 찾기(질문)로 읽기도 한다. 물은 것이 없으면 추천한다.
            u.intent == Intent.QUESTION && !asksClearly && (u.say != null || u.find.isEmpty() || ASKING.containsMatchIn(text)) -> answerQuestion(u, guarded)
            else -> recommendFor(u, guarded, rule)
        }
    }

    /** 규칙으로 읽은 요청에서 알레르기 재료를 뺀 것. */
    private fun wishOf(rule: Plan): Plan {
        val replaced = rule.substituted.filter { AllergyGuard.isAllergen(it.first, allergens) }
        return rule.copy(
            slots = rule.slots.filterNot { s -> AllergyGuard.isAllergen(s.label, allergens) || replaced.any { it.second == s.label } },
            substituted = rule.substituted - replaced.toSet(),
            missing = rule.missing.filterNot { AllergyGuard.isAllergen(it, allergens) },
        )
    }

    private fun askBack(say: String?): Outcome {
        askingBack = true
        return Outcome.Reply(say?.takeIf { '?' in it } ?: listOfNotNull(say, MSG_ASK_BACK).joinToString(" "))
    }
    private var askingBack = false

    private suspend fun recommendFor(read: Understanding, guarded: InputGuard.Result.Accepted, rule: Plan): Outcome {
        val text = guarded.text
        val reversed = AvoidedGoods.wanted(text).filter { it in read.not }
        val u = if (reversed.isEmpty()) read else read.copy(find = read.find + reversed, not = read.not - reversed.toSet())
        val previous = lastPlan
        // 고객이 추천해 달라고 한 상품이 매장에 없는데 모델이 비슷한 상품만 적었으면, 없다는 안내를 위해 그 상품도 넣는다.
        val asked = if (ASK_CUE.containsMatchIn(text)) rule.substituted.map { it.first }.filter { it !in u.not && !AllergyGuard.isAllergen(it, allergens) } else emptyList()
        val named = planner.fromWords((asked + u.find).distinct(), text)
        val keepsPrevious = previous != null && named.isEmpty &&
            (u.intent == Intent.MORE || u.intent == Intent.CHEAPER || rule.kind == Kind.EXCLUDE_ONLY)
        val base = when {
            // 제철은 오늘 날짜로 정하고, "딸기 같은 거" 는 딸기부터 보여 준다(모델은 날짜와 매장 상품을 모른다).
            rule.kind == Kind.SEASON || rule.kind == Kind.SIMILAR -> rule
            keepsPrevious -> previous!!
            // "과자도 넣어줘" 는 앞 추천에 더하고, "새콤한 게 좋겠어" 는 모델이 새로 떠올린 상품으로 바꾼다.
            u.intent == Intent.CHANGE && previous != null && (named.isEmpty || JOIN_CUE.containsMatchIn(text)) -> previous.copy(
                slots = (named.slots + previous.slots).distinctBy { it.label },
                missing = named.missing,
                substituted = named.substituted,
            )
            // 모델이 떠올린 상품이 매장에 거의 없으면("마카롱", "케이크") 고객이 말한 종류("간식")에서도 찾는다.
            !named.isEmpty -> wishOf(rule).let { w -> w.copy(slots = w.slots.filter { it.label in text }) }.takeIf { w -> !w.isEmpty && retrieve(named, Constraints(), emptySet(), cheaper = false).sumOf { it.items.size } < FEW_ITEMS }
                ?.let { w -> named.copy(slots = (named.slots + w.slots).distinctBy { it.label }) } ?: named
            // 무엇을 먹고 싶은지는 말하지 않았다. 가공하지 않은 먹거리에서 고른다.
            // "과일 알러지 있는데 디저트 추천해줘" 처럼 말했으면 그 상품에서 고른다.
            AllergyGuard.mentions(text) && ASK_CUE.containsMatchIn(text) ->
                wishOf(rule).takeUnless { it.isEmpty } ?: planner.fromWords(PLAIN_FOODS, "")
            // "아무거나 추천해줘": 되묻지 않고 여러 종류에서 고른다.
            rule.isEmpty && named.missing.isEmpty() && u.find.isEmpty() && (ASK_CUE.containsMatchIn(text) || askedBack) -> planner.basics()
            else -> rule.copy(missing = named.missing)
        }.let { b ->
            // 모델이 떠올린 상품이 알레르기 때문에 모두 빠졌으면 가공하지 않은 먹거리에서 고른다.
            val noGoods = AllergyGuard.mentions(text) && ASK_CUE.containsMatchIn(text) && retrieve(b, Constraints(), emptySet(), cheaper = false).isEmpty()
            if (noGoods) planner.fromWords(PLAIN_FOODS, "") else b
        }
        if (base.isEmpty && base.missing.isEmpty()) return askBack(safeReply(u.say, text))

        // 모델이 "두부는 있어" 의 뺄 것을 빠뜨리기도 해서 앞 추천에 있던 상품은 앱이 한 번 더 본다.
        val owned = if (previous == null) emptyList() else {
            OWNED.findAll(text).map { it.groupValues[1] }.filter { w -> previous.slots.any { it.label == w || w in it.queries } }.toList()
        }
        // "고기는 빼고" 를 모델이 앞에서 추천한 상품 이름으로 적으면 고기가 아닌 상품(야채모둠)까지 빠진다. 앱이 읽은 종류를 쓴다.
        // 앱이 모르는 말투("고기를 못 드셔서")는 모델이 읽은 것을 쓴다.
        val byModel = AvoidedGoods.fromModel(u.not.filter { it !in u.find }, text)
        avoided = AvoidedGoods.merge(avoided, byModel)
        val said = AvoidedGoods.read(text).avoided + byModel.avoided
        val fromModel = u.not.filter { it !in u.find && (said.isEmpty() || KoreanText.compact(it) in KoreanText.compact(text)) }
        val not = (fromModel.filterNot(AvoidedGoods::isKind) + avoided.avoided + owned).distinct()
        val plan = base.copy(excludeIds = base.excludeIds + rule.excludeIds + planner.idsToExclude(not.filter { it !in avoided.avoided }, text))
        // "남편이 고기를 안 좋아해" 처럼 피할 것만 말하고 찾는 것은 아직 말하지 않았다.
        if (said.isNotEmpty() && previous == null && u.find.isEmpty() && !ASK_CUE.containsMatchIn(text) && retrieve(plan, Constraints(), plan.excludeIds, cheaper = false).isEmpty()) {
            return askBack("네, ${KoreanText.topic(said.joinToString(", "))} 빼고 찾아 드릴게요. 어떤 걸 찾으세요?")
        }
        val cheaper = u.intent == Intent.CHEAPER
        val more = u.intent == Intent.MORE || (keepsPrevious && !cheaper)
        var constraints = sessionConstraints.mergedWith(guarded.constraints)
        // 새 예산을 말하지 않았을 때만 줄인다("3만원으로 더 싸게" 는 3만원).
        if (cheaper && guarded.constraints.budget == null) constraints = constraints.copy(budget = constraints.budget?.let { it * 8 / 10 })
        val exclude = if (more) shownIds.toSet() else emptySet()
        if (!more) shownIds.clear()
        val hint = listOfNotNull(
            hintOf(plan),
            u.want?.let { "고객이 원하는 것: ${it.take(MAX_WANT)}." },
            not.takeIf { it.isNotEmpty() }?.let { "고르지 않을 것: ${it.joinToString(", ")}." },
        ).joinToString(" ").ifEmpty { null }
        return recommend(text, plan, constraints, exclude, cheaper, more, hint)
    }

    /** 질문. 매장에 있는지와 가격은 카탈로그로 답하고, 나머지는 모델의 답을 검사해서 보여 준다. */
    private fun answerQuestion(u: Understanding, guarded: InputGuard.Result.Accepted): Outcome {
        val text = guarded.text
        // 카탈로그에 성분 정보가 없다. 알레르기처럼 틀리면 위험한 질문에는 모델의 답을 쓰지 않는다.
        // "내 알러지 뭐였지?" 처럼 대화를 묻는 말에는 모델이 답하되, 먹어도 된다는 말은 걸러진다.
        if (AllergyGuard.CUE.containsMatchIn(text)) return Outcome.Reply(safeReply(u.say, text) ?: MSG_CHECK_LABEL)
        if (LABEL_CUE.containsMatchIn(text)) return Outcome.Reply(MSG_CHECK_LABEL)
        val named = planner.fromWords(u.find, text)
        val constraints = sessionConstraints.mergedWith(guarded.constraints)
        val shown = shownNow()
        val aboutShown = shown.filter { item ->
            val name = KoreanText.compact(item.name)
            u.find.map(KoreanText::compact).any { it.isNotEmpty() && (it in name || name in it) }
        }

        if (PRICE_CUE.containsMatchIn(text)) {
            val items = aboutShown.ifEmpty {
                if (u.find.isEmpty()) shown else retrieve(named, Constraints(), emptySet(), cheaper = false).flatMap { it.items }
            }.take(MAX_PRICE_LINES)
            if (items.isNotEmpty()) {
                return Outcome.Reply(items.joinToString("\n", "지금 매장 가격이에요.\n") { "· ${it.name} ${"%,d".format(it.price)}원" })
            }
        }
        val asksStock = STOCK_CUE.containsMatchIn(text)
        if (named.isEmpty || (!asksStock && aboutShown.isNotEmpty())) {
            if (named.missing.isNotEmpty()) return Outcome.Reply(notices(named, hasItems = false).joinToString("\n") { "$it." })
            // 있는지 물었는데 무엇인지 못 읽었으면 모델이 "있어요" 라고 답하게 두지 않는다.
            return Outcome.Reply(if (asksStock && u.find.isNotEmpty()) MSG_ASK_BACK else safeReply(u.say, text) ?: MSG_CANNOT_ANSWER)
        }

        val pools = retrieve(named, constraints, emptySet(), cheaper = false)
        val typed = KoreanText.compact(text)
        val inStock = pools.map { it.slot.label }.filter { l -> KoreanText.compact(l) in typed && named.substituted.none { it.second == l } }
        val answer = if (asksStock) {
            inStock.takeIf { it.isNotEmpty() }?.let { "${KoreanText.topic(it.joinToString(", "))} 매장에 있어요." }
        } else {
            safeReply(u.say, text)
        }
        sessionConstraints = constraints
        shownIds.clear()
        val picks = RuleBasedRecommender.pick(pools, constraints.budget, VISIBLE_COUNT, catalog = catalogById, reasonOf = { reason(named, it) })
        return finish(named, constraints, pools, picks, RecommendationSource.RULE_BASED, message = null, answer = answer)
    }

    /** 모델 없이 규칙으로 읽는 길(모델 파일이 없거나, 형식을 계속 틀리거나, 뜻이 분명한 짧은 후속 요청). */
    private suspend fun respondByRules(request: String): Outcome {
        // "방어 같은 다른 거" 처럼 새 상품을 말하면 직전 추천의 "다른 거" 가 아니라 새 요청이다.
        val followUp = lastPlan?.let { last ->
            detectFollowUp(request)?.takeUnless { it in setOf(FollowUp.MORE, FollowUp.RETRY) && namesNewProduct(request, last) }
        }

        // ① 입력 가드 (후속 요청 "다른 거" 처럼 장보기 단어가 없는 짧은 말도 세션 안에서는 통과)
        val guarded = when (val g = guard.check(request, allowWithoutSignal = followUp != null, catalogHit = mentionsProduct(request))) {
            is InputGuard.Result.Rejected -> when {
                g.reason != InputGuard.Reason.UNCLEAR -> return Outcome.Rejected(g.reason.message)
                !WANT_CUE.containsMatchIn(request) -> return Outcome.Reply(smallTalk(request))
                // "등산 갈 때 챙길 거": 장보기 단어는 없지만 살 것을 찾는 말이다.
                else -> InputGuard.Result.Accepted(request.trim(), ConstraintExtractor.extract(request))
            }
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
                    // 사전에 없는 요청은 요청 단어로 넓게 검색한다.
                    if (AllergyGuard.mentions(guarded.text) && p.slots.all { AllergyGuard.isAllergen(it.label, allergens) }) p = planner.fromWords(PLAIN_FOODS, "")
                    if (p.isEmpty) {
                        val loose = planner.fromLooseWords(KoreanText.tokenize(guarded.text).filter { it !in ShoppingDictionary.GENERIC_WORDS }, p)
                        p = when {
                            // 없는 상품을 물었으면 없다고만 하고 다른 것으로 채우지 않는다.
                            p.missing.isNotEmpty() || retrieve(loose, constraints, emptySet(), cheaper = false).isNotEmpty() -> loose
                            WANT_CUE.containsMatchIn(guarded.text) || guarded.constraints.budget != null -> planner.basics(p)
                            else -> return Outcome.Reply(smallTalk(guarded.text))
                        }
                    }
                }
                p
            }
        }
        return recommend(guarded.text, plan, constraints, exclude, cheaper, more = followUp == FollowUp.MORE, hint = hintOf(plan))
    }

    /** 모델 없이 하는 짧은 대답. 장보기로 읽히지 않는 말을 "안 돼요" 로 끊지 않고 이어 간다. */
    private fun smallTalk(text: String): String = when {
        THANKS.containsMatchIn(text) -> MSG_THANKS
        HELLO.containsMatchIn(text) -> MSG_HELLO
        // 앞에서 이미 물었으면 같은 문장을 거듭하지 않는다.
        askedBack -> MSG_ASK_AGAIN
        else -> MSG_ASK_BACK.also { askingBack = true }
    }

    private suspend fun recommend(
        text: String,
        plan: Plan,
        constraints: Constraints,
        exclude: Set<Long>,
        cheaper: Boolean,
        more: Boolean,
        hint: String?,
    ): Outcome {
        // ③ 슬롯별 검색
        val pools = retrieve(plan, constraints, exclude + plan.excludeIds, cheaper)
        // "더 저렴하게": 방금 보여 준 것과 다른 상품이 있고 합계도 더 싸야 한다. 없으면 같은 상품을 되풀이하지 않고 가장 저렴하다고 말한다.
        val before = if (cheaper) shownNow().map { it.id }.toSet() else emptySet()
        val comparable = before.isNotEmpty() && before.any { id -> plan.slots.any { slot -> retriever.searchSlot(slot, plan.context, null, emptySet(), Int.MAX_VALUE).any { it.id == id } } }
        val limit = if (comparable) constraints.copy(budget = minOf(constraints.budget ?: Int.MAX_VALUE, lastTotal - 1)) else constraints
        val byRules = { RuleBasedRecommender.pick(pools, limit.budget, VISIBLE_COUNT, catalog = catalogById, reasonOf = { reason(plan, it) }) }
        if (comparable && byRules().all { it.productId in before }) {
            // 예산을 20% 줄여서 못 찾은 것이면, 줄인 예산 대신 방금 보여 준 금액보다 싸기만 하면 된다.
            val justBelow = lastTotal - 1
            if (constraints.budget != null && constraints.budget < justBelow) {
                return recommend(text, plan, constraints.copy(budget = justBelow), exclude, cheaper, more, hint)
            }
            shownIds += lastBatch
            return Outcome.Reply(cheapest(shownNow().minBy { it.price }))
        }
        sessionConstraints = constraints
        if (pools.isEmpty()) {
            // 매장에는 있는데 알레르기 때문에 모두 뺐으면 그렇다고 말한다. "찾지 못했어요" 라고 하면 없는 줄 안다.
            if (!more && riskyIds.isNotEmpty() && retrieve(plan, constraints, exclude + plan.excludeIds, cheaper, emptySet()).isNotEmpty()) {
                return Outcome.Reply(AllergyGuard.allRemoved(allergens))
            }
            lastPlan = plan.copy(missing = emptyList(), substituted = emptyList())
            if (!more && plan.slots.isNotEmpty() && avoided.avoided.isNotEmpty() && plan.missing.isEmpty()) {
                return Outcome.Reply("${avoided.avoided.joinToString(", ")} 종류를 빼면 남는 상품이 없어요. 다른 종류로 찾아 드릴까요?")
            }
            return Outcome.Recommended(
                candidates = emptyList(), source = RecommendationSource.RULE_BASED, constraints = constraints,
                dropped = emptyList(), notices = if (more) emptyList() else notices(plan, hasItems = false),
                emptyMessage = if (more || plan.kind == Kind.EXCLUDE_ONLY) MSG_NO_MORE else MSG_NOT_FOUND,
            )
        }

        // ④ 후보표 → 모델 선택(실패하면 규칙 기반)
        val rows = buildTable(pools)
        val reasonOf = { slot: Slot -> reason(plan, slot) }
        onSearched(rows.map { it.slot.label }.distinct())
        val modelSelection = (if (engine.isAvailable()) selectWithModel(text, limit, rows, hint, reasonOf) else null)
            ?.takeUnless { m -> comparable && m.picks.all { it.productId in before } }
        val picks = modelSelection?.picks
            ?: byRules()
        // 예산이 남으면 펼친 부분을 채운다(최대 15개). 더 싸게 해 달라고 했으면 늘리지 않는다.
        val extra = if (constraints.budget != null && !comparable) {
            RuleBasedRecommender.pick(pools, constraints.budget, OutputValidator.MAX_CANDIDATES, picks, catalogById, reasonOf)
        } else {
            emptyList()
        }
        return finish(
            plan, constraints, pools, picks + extra,
            source = if (modelSelection != null) RecommendationSource.MODEL else RecommendationSource.RULE_BASED,
            // 매장에 없는 상품을 골랐다고 말하면("방어를 골랐어요") 버리고 하네스 문구를 쓴다.
            message = modelSelection?.message?.takeUnless { m ->
                !ABSENT_CUE.containsMatchIn(m) &&
                    ((plan.missing + plan.substituted.map { it.first }).any { it in m } || namesAbsentGoods(m, text))
            },
        )
    }

    /** ⑤ 출력 검증(카탈로그 값으로 덮어쓰기, 예산 초과분 제거) 뒤 세션에 남긴다. */
    private fun finish(
        plan: Plan,
        constraints: Constraints,
        pools: List<SlotPool>,
        picks: List<RawCandidate>,
        source: RecommendationSource,
        message: String?,
        answer: String? = null,
    ): Outcome {
        val validated = OutputValidator.validate(picks, catalogById, constraints.budget)
        lastPlan = plan.copy(missing = emptyList(), substituted = emptyList())
        shownIds += validated.candidates.map { it.productId }
        lastBatch = validated.candidates.map { it.productId }.toSet()
        lastTotal = validated.candidates.take(VISIBLE_COUNT).sumOf { it.unitPrice * it.quantity }
        return Outcome.Recommended(
            candidates = validated.candidates,
            source = source,
            constraints = constraints,
            dropped = validated.dropped,
            notices = notices(plan, hasItems = validated.candidates.isNotEmpty()),
            emptyMessage = if (validated.candidates.isEmpty()) MSG_NOT_FOUND else null,
            basis = basisOf(pools, validated.candidates),
            // 예산 때문에 뺀 상품이 있으면 모델의 문장에 화면에 없는 상품이 나온다.
            modelMessage = message.takeIf { validated.dropped.isEmpty() },
            answer = answer,
        )
    }

    // ---- 대화 기억(기기 메모리에만) ----

    private fun shownNow(): List<CatalogItem> = lastBatch.mapNotNull(catalogById::get).take(VISIBLE_COUNT)

    /** 거절한 말(주입 시도 등)은 다음 요청의 문맥으로 넣지 않는다. */
    private fun remember(request: String, outcome: Outcome) {
        val reply = when (outcome) {
            is Outcome.Rejected -> return
            is Outcome.Reply -> outcome.message
            is Outcome.Recommended ->
                if (outcome.candidates.isEmpty()) "맞는 상품이 없다고 안내함"
                else "추천함: " + outcome.candidates.take(3).joinToString(", ") { it.name.take(16) }
        }
        turns += request.trim().take(MAX_TURN_CHARS) to reply.replace('\n', ' ').take(MAX_TURN_CHARS)
        while (turns.size > MAX_TURNS) turns.removeAt(0)
    }

    /** "다른 거 보여줘", "더 저렴하게", "과일 추가" 처럼 후속 표현 말고는 다른 뜻이 없는 말. "매운 거 더 줘" 는 모델이 읽는다. */
    private fun isPlainFollowUp(text: String): Boolean {
        if (lastPlan == null) return false
        val followUp = detectFollowUp(text) ?: return false
        val rest = KoreanText.rawTokens(FOLLOW_UP_CUES.fold(text) { t, cue -> t.replace(cue, " ") })
            .filter { t -> t.length >= 2 && KoreanText.stems(t).none { it in ShoppingDictionary.GENERIC_WORDS } }
        return if (followUp == FollowUp.ADD) rest.isNotEmpty() && productWords(rest.joinToString(" ")).size == rest.size else rest.isEmpty()
    }

    /** 모델이 쓴 답변 중 화면에 내도 되는 것만. "땅콩은 빼고 찾을게요" 는 되지만 "드셔도 괜찮아요" 는 안 된다. */
    private fun safeReply(say: String?, request: String): String? =
        ModelTextGuard.message(say, ModelTextGuard.REPLY_SENTENCES, ModelTextGuard.MAX_REPLY)?.takeUnless {
            (allergens.isNotEmpty() || allergyUnknown) && EAT_PROMISE.containsMatchIn(it) || !ABSENT_CUE.containsMatchIn(it) && !AllergyGuard.isAllergen(it, allergens) && namesAbsentGoods(it, request)
        }

    /** 알레르기가 있는 고객에게 "땅콩이 없어요", "안심하세요" 처럼 모델이 확인할 수 없는 말을 하는지. */
    private fun promisesSafety(text: String): Boolean =
        allergens.isNotEmpty() && (AllergyGuard.isAllergen(text, allergens) || SAFETY_CLAIM.containsMatchIn(text))

    /** 매장에 없는 상품을 말하는지. 고객이 먼저 말한 상품은 괜찮다. */
    private fun namesAbsentGoods(message: String, request: String): Boolean {
        val typed = KoreanText.compact(request)
        return KoreanText.rawTokens(message).any { t ->
            val stems = KoreanText.stems(t).filter { it.length >= 2 }
            stems.none { retriever.exactMatches(it).isNotEmpty() || it in RelatedGoods.types || it in typed } &&
                stems.any { RelatedGoods.knows(it) || it in ShoppingDictionary.COMMON_GOODS || it in ShoppingDictionary.substitutes }
        }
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
        if (allergens.isNotEmpty()) {
            out += AllergyGuard.notice(allergens, again = allergyNoticed)
            allergyNoticed = true
        }
        if (plan.kind == Kind.SEASON) {
            out += if (hasItems) "${plan.title} 상품으로 골랐어요" else "${plan.title} 상품은 지금 매장에 없어요"
        }
        if (plan.kind == Kind.BASICS && hasItems) out += "여러 종류에서 골고루 골랐어요. 드시고 싶은 음식을 말씀해 주시면 더 맞게 골라 드릴게요"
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
    private fun retrieve(plan: Plan, c: Constraints, exclude: Set<Long>, cheaper: Boolean, risky: Set<Long> = riskyIds): List<SlotPool> {
        // 예산 감안: 슬롯이 여럿이면 한 상품이 예산의 60% 를 넘지 않게(15만원에 9만원짜리 갈비 방지).
        val maxPrice = c.budget?.let { if (plan.slots.size >= 2) it * 6 / 10 else it }
        val used = HashSet<Long>()
        val avoidedNow = avoidedIds
        return plan.slots.mapNotNull { slot ->
            val without = exclude + used + risky + avoidedNow
            val items = if (cheaper) cheaperIn(slot, plan, maxPrice, without) else retriever.searchSlot(slot, plan.context, maxPrice, without, POOL_SIZE)
            used += items.map { it.id }
            if (items.isEmpty()) null else SlotPool(slot, items)
        }
    }

    /** 방금 보여 준 것보다 싼 상품을 싼 순서로. 그런 상품이 없는 슬롯은 보여 준 것 중 가장 싼 것만 남긴다. */
    private fun cheaperIn(slot: Slot, plan: Plan, maxPrice: Int?, without: Set<Long>): List<CatalogItem> {
        val before = shownNow().map { it.id }.toSet()
        val (shown, others) = retriever.searchSlot(slot, plan.context, null, without, Int.MAX_VALUE).partition { it.id in before }
        val ceiling = shown.maxOfOrNull { it.price } ?: Int.MAX_VALUE
        val affordable = { item: CatalogItem -> maxPrice == null || item.price <= maxPrice }
        return others.filter { it.price < ceiling && (shown.isNotEmpty() || affordable(it)) }.take(POOL_SIZE).sortedBy { it.price }
            .ifEmpty { listOfNotNull(shown.minByOrNull { it.price }) }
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
        val avoid = allergens.takeIf { it.isNotEmpty() }?.let { "고객은 ${it.joinToString(", ")} 알레르기가 있다. 그 상품은 이미 뺐으니 말하지 않는다." }
        val tableCatalog = rows.associate { it.item.id to it.item }
        val user = PromptBuilder.selectUser(request, constraints, rows, listOfNotNull(avoid, hint).joinToString(" ").ifEmpty { null }, if (talked) turns.map { it.first } else emptyList())
        repeat(MAX_FORMAT_RETRIES) { i ->
            val output = runCatching {
                engine.generate(PromptBuilder.SELECT_SYSTEM, if (i == 0) user else user + PromptBuilder.FORMAT_REMINDER)
            }.getOrElse { return null }
            val selection = try {
                ModelOutputParser.parseSelection(output)
            } catch (e: ModelFormatException) {
                return@repeat
            }
            // 후보표 밖 번호는 버린다 → 없는 상품이 끼어들 경로가 없다.
            val raw = selection.picks.mapNotNull { p ->
                byNumber[p.number]?.let { row ->
                    val why = ModelTextGuard.reason(p.reason)?.takeUnless(::promisesSafety)
                    RawCandidate(row.item.id, packs(p.quantity, row.item), if (why != null) "${row.slot.label} · $why" else reasonOf(row.slot))
                }
            }
            val validated = OutputValidator.validate(raw, tableCatalog, constraints.budget).candidates.take(VISIBLE_COUNT)
            if (validated.isEmpty()) return null
            return ModelSelection(
                validated.map { RawCandidate(it.productId, it.quantity, it.reason) },
                ModelTextGuard.message(selection.say)?.takeUnless(::promisesSafety),
            )
        }
        return null
    }

    /** 모델이 상품 이름의 낱개 수("x 12")를 수량으로 베껴 쓰면 한 묶음으로 본다. */
    private fun packs(quantity: Int, item: CatalogItem): Int =
        if (quantity > 1 && Regex("""\d+""").findAll(item.name + " " + item.unitDesc).any { it.value == quantity.toString() }) 1 else quantity

    companion object {
        /** 요청마다 가장 먼저 쓰는 시스템 지시. [LlmEngine.prepare] 로 미리 읽어 둔다. */
        const val FIRST_PROMPT = PromptBuilder.UNDERSTAND_SYSTEM
        const val VISIBLE_COUNT = 5
        fun cheapest(item: CatalogItem) = "보여 드린 것보다 더 저렴한 상품은 없어요. 이 중에서는 ${item.name}(${"%,d".format(item.price)}원)의 가격이 가장 낮아요."
        const val MAX_FORMAT_RETRIES = 3
        /** 모델에게 보여 줄 후보 수(10~20개). 많으면 느리고 작은 모델이 헷갈린다. */
        const val MAX_TABLE_ROWS = 20
        const val POOL_SIZE = 15
        private const val FEW_ITEMS = 5
        const val MAX_UNDERSTAND_TRIES = 2
        /** 모델에 넣는 앞 대화 수와 한 줄 길이. 길면 느려진다. */
        const val MAX_TURNS = 4
        const val MAX_TURN_CHARS = 80
        private const val MAX_WANT = 60
        private const val MAX_PRICE_LINES = 3
        const val PRIVACY_NOTICE = "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요"
        const val MSG_NOT_FOUND = "관련 상품을 찾지 못했어요"
        const val MSG_NO_MORE = "더 보여드릴 상품이 없어요"
        const val MSG_CHAT = "네, 말씀해 주세요. 드시고 싶은 음식이나 필요한 상황을 알려 주시면 상품을 찾아볼게요."
        const val MSG_ASK_BACK = "어떤 상품이 필요하세요? 누가 언제 드실지 말씀해 주시면 거기에 맞춰 골라 드릴게요."
        const val MSG_ASK_AGAIN = "제가 잘 못 알아들었어요. '라면', '아이 간식', '집들이 음식'처럼 말씀해 주시겠어요?"
        const val NOTICE_HEALTH = "드셔도 괜찮은지는 제가 확인할 수 없어요. 포장 표시를 보시고, 걱정되면 의사나 약사에게 확인해 주세요"
        const val MSG_HELLO = "안녕하세요! 드시고 싶은 음식이나 필요한 상품을 말씀해 주시면 매장 상품에서 골라 드릴게요."
        const val MSG_THANKS = "도움이 되었다니 기뻐요. 더 필요한 상품이 있으면 말씀해 주세요."
        const val MSG_CANNOT_ANSWER = "그건 제가 정확히 알기 어려워요. 찾으시는 상품이나 요리를 알려 주시면 골라 드릴게요."
        const val MSG_CHECK_LABEL = "성분·알레르기·보관 기한은 제가 확인할 수 없어요. 상품 포장의 표시를 꼭 확인해 주세요."

        const val MSG_ASK_ALLERGY = "어떤 음식에 알레르기가 있으세요? 재료를 말씀해 주시면 그 재료가 들어 있을 만한 상품은 빼고 찾아 드릴게요."
        const val MSG_ASK_ALLERGY_AGAIN = "재료 이름을 한 번만 더 알려 주시겠어요? 땅콩, 우유, 새우처럼 말씀해 주시면 돼요."
        const val MSG_ASK_FOOD_ALLERGY = "그러시군요. 혹시 못 드시는 음식도 있으세요? 있으면 그 재료는 빼고 찾아 드릴게요."
        const val MSG_ALLERGY_NOT_SURE = "그러면 제가 어떤 상품을 빼야 할지 알 수 없어요. 재료를 알게 되시면 언제든 말씀해 주시고, 그 전에는 병원에서 확인해 보시는 게 좋아요. 지금은 어떤 상품을 찾으세요?"
        const val MSG_NO_ALLERGY = "네, 알레르기는 없는 걸로 알고 찾아 드릴게요. 어떤 상품이 필요하세요?"
        const val NOTICE_ALLERGY_UNKNOWN = "어떤 재료에 알레르기가 있으신지 아직 몰라서 빼지 못했어요. 재료를 말씀해 주시면 빼고 다시 골라 드릴게요"
        private const val MAX_ALLERGY_TRIES = 2
        /** 되물은 데 대한 답이 아니라 다른 상품을 찾는 말("라면 사려고요"). */
        private val BUY_CUE = Regex("""사려|사고|사러|사야|살\s*(거|래|까)|싶|필요|찾아|찾고""")
        private val NOTHING = Regex("""^\s*(아뇨|아니|없|괜찮)""")
        private val NOT_SURE = Regex("""모르|몰라|기억\s*(이|안)|글쎄""")
        private val RECALL = Regex("""기억|뭐였|뭐라고|말했""")
        private val MORE_ALLERGY = Regex("""다른|또|하나\s*더|[지기쥐]도\s*있""")
        private val CAT = Regex("""고양이|반려묘|냥이""")
        private val DOG = Regex("""강아지|반려견|애견|댕댕이""")
        private val PET_GOODS = Regex("""간식|사료|껌|장난감|용품""")
        /** 상품 이름·분류·태그에서 반려동물용인지 보는 말. */
        private val CAT_ITEM = Regex("""고양이|반려묘|애묘|(?<![가-힣])캣""")
        private val DOG_ITEM = Regex("""강아지|반려견|애견""")
        private val PET_ITEM = Regex("""반려동물|펫푸드|사료""")
        private val PET_SNACK = Regex("""껌|져키|저키|육포|트릿|덴탈""")
        private val PET_ALLERGY = Regex("""(강아지|고양이|반려견|반려묘|댕댕이|냥이)(가|한테|는|도)\s""")
        /** 매장이나 사전에 없지만 알레르기 재료로 흔히 말하는 것. */
        private val FOODS = setOf("망고", "바나나", "사과", "키위", "참외", "수박", "파인애플", "아보카도", "딸기", "포도", "마늘", "양파", "버섯", "감자", "옥수수", "쌀", "꿀", "번데기", "카페인", "초콜릿")
        private val PLAIN_FOODS = listOf("과일", "채소", "소고기", "돼지고기", "계란")
        private val SAFETY_CLAIM = Regex("""안전|안심|알레르기|알러지|걱정|없는|없이|무첨가|들어\s*있지|들어가지""")
        private val EAT_PROMISE = Regex("""안전|안심|걱정\s*(없|마|안)|괜찮|드셔도|먹어도|드실\s*수\s*있|무첨가|들어\s*있지|들어가지\s*않|없는\s*상품이""")
        /** 방금 들은 알레르기를 다시 묻는 말("어떤 음식에 알레르기가 있으신지", "우유가 알레르기인가요?"). */
        private val ASKS_KNOWN_ALLERGY = Regex("""(어떤|무슨)[^.?!]{0,12}(알레르기|알러지)|(알레르기|알러지)(인가요|신가요|이신가요)""")
        private val ASK_CUE = Regex("""추천|골라|담아|찾아\s*줘""")
        private val PET = Regex("""(강아지|고양이|반려견|반려묘|반려동물|애견|애완|댕댕이|냥이).{0,8}(간식|사료|먹|밥|껌|장난감|용품|줄\s*(거|것)|추천|주려)""")
        private val HEALTH = Regex("""임산부|임신|수유|당뇨|고혈압|신장\s*질환|환자""")
        /** 무엇인지는 못 읽었지만 상품을 골라 달라는 말. */
        private val WANT_CUE = Regex("""추천|골라|담아|챙겨|인기|잘\s*나가|맛있|가성비|먹|마실|사지|살까|살\s*거|사야|사고\s*싶|사\s*가|장\s*봐|비었|채워|재료|(챙길|드실)\s*(거|것)|[한은]\s*(거|것)""")
        private val HELLO = Regex("""안녕|하이|반가|헬로|처음""")
        private val THANKS = Regex("""고마|감사|땡큐""")
        private val PRICE_CUE = Regex("""얼마(?!나)|가격|몇\s*원""")
        private val STOCK_CUE = Regex("""(있어|있나|있니|있을까|파나|팔아|파니|팔까)\s*요?\s*[?.!]*\s*$""")
        private val ASKING = Regex("""\?|있어|있나|있니|파나|팔아|얼마|가격|뭐|무엇|어떻|어떤|어디|언제|왜|몇|까\s*$|나요|돼""")
        private val LABEL_CUE = Regex("""알레르기|알러지|앨러지|성분|임신|임산부|수유|유통\s*기한|소비\s*기한|칼로리|영양\s*정보|원산지""")
        private val JOIN_CUE = Regex("""추가|넣|담아|같이|함께|[가-힣]도(?![가-힣])""")
        /** "두부는 (집에) 있어". 물음표가 있으면 매장에 있는지 묻는 말이다. */
        private val OWNED = Regex("""([가-힣]+?)[은는]\s*(?:이미\s*|벌써\s*|집에\s*)*(?:있(?:어|음|으니|거든|는데)|질렸|질려)(?![^.,!]*\?)""")
        private val ABSENT_CUE = Regex("비슷|대신|없")

        private val CHEAPER = Regex("""더\s*(저렴|싸|싼)|저렴하게|저렴한\s*(걸|거|것)|싸게|싼\s*(걸|거|것)|너무\s*비싸|비싸(요|네|다)""")
        private val RETRY = Regex("""다시\s*(추천|골라|해|뽑|찾)""")
        private val MORE = Regex("""다른\s*(거|것|걸|건|상품|제품|것도)|더\s*(보여|줘|추천|골라|있|없|찾)|^\s*(또|더)\s*$|^\s*또\b|더\s*보기""")
        private val ADD = Regex("""추가|더\s*넣|도\s*(담아|넣어|추가|줘|같이)""")

        /** 앞의 표현을 지우고 남는 끝말("더 저렴" + "하게")까지 지운다. */
        private val FOLLOW_UP_CUES = listOf(CHEAPER, RETRY, MORE, ADD, Regex("""(?<![가-힣])(하게|한|걸로|거로|것으로|해\s*줘|해\s*주세요|주세요)(?![가-힣])"""))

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
