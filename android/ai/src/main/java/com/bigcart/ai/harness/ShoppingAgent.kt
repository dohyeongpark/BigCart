package com.bigcart.ai.harness

/**
 * A01 하네스. 처리 순서:
 * (카탈로그 동기화는 호출 전에 끝남) → 입력 가드 → RAG 검색 → Gemma 도구 호출 → 출력 검증
 * → (화면에서) 사용자 확인 → 후속 요청 → 실패 처리(규칙 기반 폴백)
 *
 * 대화 내용은 이 객체 안(기기 메모리)에만 있고 서버로 보내지 않는다.
 */
class ShoppingAgent(
    private val engine: LlmEngine,
    private val catalog: List<CatalogItem>,
) {
    private val catalogById = catalog.associateBy { it.id }
    private val retriever = ProductRetriever(catalog)
    private val guard = InputGuard(
        catalog.flatMap { listOf(it.name, it.category) + it.keywords }.toSet(),
    )

    /** 후속 요청을 위해 이전 제약을 기억한다. */
    private var sessionConstraints = Constraints()

    sealed interface Outcome {
        data class Rejected(val message: String) : Outcome
        data class Recommended(
            val candidates: List<Candidate>,
            val source: RecommendationSource,
            val constraints: Constraints,
            val dropped: List<OutputValidator.Dropped>,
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
    }

    suspend fun run(request: String): Outcome {
        // 1) 입력 가드
        val guarded = when (val g = guard.check(request)) {
            is InputGuard.Result.Rejected -> return Outcome.Rejected(g.reason.message)
            is InputGuard.Result.Accepted -> g
        }
        val constraints = sessionConstraints.mergedWith(guarded.constraints)
        sessionConstraints = constraints

        // 2) RAG 검색
        val context = retriever.search(guarded.text, maxPrice = constraints.budget, limit = 15)

        // 3) 모델 도구 호출 (모델이 없으면 바로 폴백)
        val raw = if (engine.isAvailable()) runToolLoop(guarded.text, constraints, context) else null

        // 4) 출력 검증
        if (raw != null) {
            val validated = OutputValidator.validate(raw, catalogById, constraints.budget)
            if (validated.candidates.isNotEmpty()) {
                return Outcome.Recommended(validated.candidates, RecommendationSource.MODEL, constraints, validated.dropped)
            }
        }

        // 5) 실패 처리: 규칙 기반 추천
        val fallback = RuleBasedRecommender.recommend(guarded.text, constraints, retriever, catalogById)
        return Outcome.Recommended(fallback, RecommendationSource.RULE_BASED, constraints, emptyList())
    }

    /** 형식 오류는 재시도, 연속 [MAX_FORMAT_RETRIES]회 실패하면 null(폴백). 도구 호출은 [MAX_TOOL_CALLS]회까지. */
    private suspend fun runToolLoop(
        request: String,
        constraints: Constraints,
        context: List<CatalogItem>,
    ): List<RawCandidate>? {
        val transcript = mutableListOf<String>()
        val candidates = mutableListOf<RawCandidate>()
        var toolCalls = 0
        var formatFailures = 0

        while (toolCalls < MAX_TOOL_CALLS) {
            val output = runCatching {
                engine.generate(PromptBuilder.build(request, constraints, context, transcript))
            }.getOrElse { return null }

            val call = try {
                ModelOutputParser.parse(output)
            } catch (e: ModelFormatException) {
                formatFailures++
                if (formatFailures >= MAX_FORMAT_RETRIES) return null
                continue
            }
            formatFailures = 0
            toolCalls++

            when (call) {
                is ToolCall.SearchProducts -> {
                    val found = retriever.search(call.query, call.category, call.maxPrice ?: constraints.budget, limit = 8)
                    transcript += "[searchProducts 결과] " + found.joinToString { "id=${it.id} ${it.name} ${it.price}" }
                }
                is ToolCall.AddCandidate -> {
                    candidates += RawCandidate(call.productId, call.quantity, call.reason)
                    transcript += "[addCandidate 완료] id=${call.productId}"
                }
                ToolCall.Finish -> return candidates
            }
        }
        return candidates
    }

    companion object {
        const val MAX_TOOL_CALLS = 8
        const val MAX_FORMAT_RETRIES = 3
        const val PRIVACY_NOTICE = "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요"
        /** GMS(GPT mini) 엔진을 쓸 때. 요청 문장과 매장 상품 목록만 AI 로 보내고 주문 이력은 보내지 않는다. */
        const val PRIVACY_NOTICE_CLOUD = "AI가 추천을 도와요 · 요청 문장만 보내고 주문 이력은 보내지 않아요"
    }
}
