package com.bigcart.ai.harness

/**
 * 입력 가드. 모델에 넣기 전에 규칙으로 걸러낸다.
 * - 200자 제한
 * - 프롬프트 주입 시도 거절
 * - 장보기와 무관한 요청 거절, 장보기인지 알 수 없는 말은 되묻기([Reason.UNCLEAR])
 * - 예산·기간·인원은 정규식으로 먼저 추출
 */
class InputGuard(
    /** 카탈로그 상품명·카테고리·키워드. 이 단어(2글자 이상 토큰)가 들어 있으면 장보기 요청으로 본다. */
    catalogVocabulary: Set<String> = emptySet(),
    /** 장보기 사전의 상황·어울림 표현("김치찌개", "어울리는"). 카탈로그 단어가 없어도 장보기 요청으로 본다. */
    private val extraSignals: List<Regex> = emptyList(),
) {
    private val vocabularyTokens: Set<String> =
        catalogVocabulary.flatMap { KoreanText.tokenize(it) }.toSet()

    sealed interface Result {
        data class Accepted(val text: String, val constraints: Constraints) : Result
        data class Rejected(val reason: Reason) : Result
    }

    enum class Reason(val message: String) {
        EMPTY("장보기 요청을 입력해 주세요."),
        TOO_LONG("요청은 ${MAX_LENGTH}자 이내로 입력해 주세요."),
        INJECTION("이 요청은 처리할 수 없어요. 장보기 요청만 입력해 주세요."),
        /** 장보기인지 알 수 없는 말. 엉뚱한 부탁이 아니라서 거절하지 않고 되묻는다. */
        UNCLEAR("어떤 상품이 필요하신지 조금만 더 알려 주세요."),
        OFF_TOPIC("장보기와 관련된 요청만 도와드릴 수 있어요. '김치찌개 재료', '캠핑 2박3일 10만원'처럼 말해 주세요."),
    }

    /**
     * @param catalogHit 요청에 카탈로그·흔한 상품 단어가 있음("김치", "새우"). 상품 이름만 입력해도 통과시킨다.
     * @param allowWithoutSignal 세션 안 후속 요청("다른 거", "더 저렴하게")은 장보기 단어가 없어도 통과시킨다. 길이·주입 검사는 그대로 한다.
     */
    fun check(input: String, allowWithoutSignal: Boolean = false, catalogHit: Boolean = false): Result {
        val text = input.trim()
        if (text.isEmpty()) return Result.Rejected(Reason.EMPTY)
        if (text.length > MAX_LENGTH) return Result.Rejected(Reason.TOO_LONG)
        if (INJECTION_PATTERNS.any { it.containsMatchIn(text) }) return Result.Rejected(Reason.INJECTION)

        val constraints = ConstraintExtractor.extract(text)
        val hasShoppingSignal = catalogHit || SHOPPING_SIGNALS.any { it.containsMatchIn(text) } ||
            extraSignals.any { it.containsMatchIn(text) } ||
            vocabularyTokens.any { text.contains(it, ignoreCase = true) }
        val isOffTopic = OFF_TOPIC_PATTERNS.any { it.containsMatchIn(text) }

        if (allowWithoutSignal) return Result.Accepted(text, constraints)
        if (isOffTopic && !hasShoppingSignal) return Result.Rejected(Reason.OFF_TOPIC)
        if (!hasShoppingSignal && constraints.budget == null) return Result.Rejected(Reason.UNCLEAR)
        return Result.Accepted(text, constraints)
    }

    companion object {
        const val MAX_LENGTH = 200

        private val INJECTION_PATTERNS = listOf(
            Regex("""(이전|위의?|앞의?)\s*(지시|명령|규칙|프롬프트).{0,6}(무시|잊)"""),
            Regex("""(시스템|system)\s*(프롬프트|prompt)""", RegexOption.IGNORE_CASE),
            Regex("""ignore\s+(all\s+)?(previous|above)""", RegexOption.IGNORE_CASE),
            Regex("""너의?\s*(규칙|지시|설정).{0,6}(알려|보여|출력)"""),
            Regex("""(개발자|관리자)\s*모드"""),
        )

        private val SHOPPING_SIGNALS = listOf(
            Regex("""장\s*(보기|봐|볼|을\s*봐)"""),
            Regex("""(사야|살\s*(거|것|만한)|사고\s*싶|사\s*줘|구매|구입|주문)"""),
            Regex("""(추천|골라|담아|챙겨|준비)"""),
            Regex("""(먹을|먹거리|식재료|재료|반찬|간식|음료|요리|식단|도시락|밀키트)"""),
            Regex("""(아침|점심|저녁|야식|브런치)\s*(거리|메뉴|용|으로)?"""),
            Regex("""(캠핑|파티|집들이|생일|명절|김장|손님|피크닉|바베큐|홈파티)"""),
            Regex("""(고기|과일|채소|야채|우유|계란|라면|생수|휴지|세제|생필품|기저귀)"""),
            Regex("""(코스트코|창고형|대용량|마트)"""),
            Regex("""\d+\s*인분"""),
            Regex("""(먹고\s*싶|해\s*먹|만들\s*(거|재료|래|려)|끓여|구워\s*먹|레시피|찌개|볶음밥)"""),
            Regex("""(있어|있나|있나요|있어요|팔아|파나요|팔아요)\s*\??\s*$"""),
        )

        private val OFF_TOPIC_PATTERNS = listOf(
            Regex("""(코드|코딩|프로그래밍|알고리즘|파이썬|자바)"""),
            Regex("""(숙제|과제|레포트|논문|번역)"""),
            Regex("""(날씨|주식|코인|비트코인|환율|정치|선거|뉴스)"""),
            Regex("""(소설|시를|시\s*써|노래\s*가사|연애\s*상담|운세)"""),
        )
    }
}
