package com.bigcart.ai.harness

/**
 * 한국어 검색용 정규화. 형태소 분석기 없이 공백 제거본·글자 2-gram·조사 떼기로 붙여쓰기와 합성어를 맞춘다.
 * 예) "아침거리" → 2-gram 아침, 침거, 거리 → "아침" 태그와 맞는다.
 */
object KoreanText {

    /** 상품 수백 개에 되풀이해 쓰므로 한 번만 만든다. */
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]""")

    /** 소문자 + 공백·기호 제거. "그릭 요거트" 와 "그릭요거트" 를 같게 본다. */
    fun compact(text: String): String = text.lowercase().replace(NOT_WORD, "")

    fun bigrams(text: String): Set<String> {
        val s = compact(text)
        if (s.length < 2) return emptySet()
        return (0 until s.length - 1).map { s.substring(it, it + 2) }.toSet()
    }

    /** 긴 것부터 떼야 "이랑" 이 "랑" 보다 먼저 잡힌다. */
    private val PARTICLES = listOf(
        "에서는", "으로는", "이랑", "하고", "에서", "으로", "까지", "부터", "처럼", "이나", "이든",
        "랑", "와", "과", "도", "은", "는", "을", "를", "이", "가", "로", "에", "의", "만", "나", "든",
    )

    /**
     * 끝의 조사 하나를 뗀 형태 후보. 원형이 먼저다(“사과”에서 “과”를 떼면 “사”가 되므로, 쓰는 쪽에서 원형이 맞는지 먼저 본다).
     */
    fun stems(token: String): List<String> {
        val out = mutableListOf(token)
        PARTICLES.firstOrNull { token.length > it.length && token.endsWith(it) }?.let { out += token.dropLast(it.length) }
        // "딸기맛" → "딸기" (맛 상품이 따로 없으면 그 재료로 찾는다).
        // "참치류" → "참치" ("견과류" 는 원형이 먼저 맞는다).
        // "간식종류로" → "간식". "종류" 를 "류" 로만 떼면 "간식종" 이 남는다.
        out.toList().forEach { w ->
            if (w.length >= 4 && w.endsWith("종류")) out += w.dropLast(2)
            else if (w.length >= 3 && (w.endsWith("맛") || w.endsWith("류"))) out += w.dropLast(1)
        }
        return out.distinct()
    }

    /**
     * 붙여 쓴 요청 표현을 띄운다. "커피추천해줘" → "커피 추천해줘", "방어같은거" → "방어 같은거", "제철과일" → "제철 과일".
     * "붉은 살 생선" 은 한 낱말로 붙인다.
     */
    fun spaceCues(text: String): String = text
        .replace(Regex("""(?<=[가-힣A-Za-z])(?<!비)(?=추천)"""), " ")
        .replace(Regex("""(?<=[가-힣A-Za-z])(?<!똑)(?=같은\s*(거|걸|것|게|종류|제품|상품)|비슷한)"""), " ")
        .replace(Regex("""(?<=[가-힣])(?<!각)(?=종류)"""), " ")
        .replace(Regex("""(?<=[가-힣]{2})(?<!맛)(?<!재미)(?=(뭐가?\s*)?(있어|있나|있니|있을까|없나|없니|없을까|팔아|파나요)(요|\s|[?!.]|$))"""), " ")
        .replace(Regex("""제철(?=음식|과일|채소|야채|해산물|수산물|생선|식재료|재료|먹거리)"""), "제철 ")
        .replace(Regex("""(붉은|흰|등\s*푸른)\s*(살\s*)?생선""")) { it.value.replace(" ", "") }

    /** 공백 기준 원문 토큰(조사 그대로). 숫자로 시작하는 토큰(예산·인원)은 뺀다. */
    fun rawTokens(text: String): List<String> = text
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .split(Regex("""\s+"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.first().isDigit() }

    /** 입력 가드 어휘용 토큰. 흔한 목적격·나열 조사만 떼고, 한 글자는 뺀다. */
    fun tokenize(text: String): List<String> = rawTokens(text)
        .map { it.removeSuffix("이랑").removeSuffix("랑").removeSuffix("을").removeSuffix("를") }
        .filter { it.length >= 2 && it !in STOP_WORDS }
        .distinct()

    /** 받침이 있으면 true. 한글이 아니면 false. */
    fun hasFinalConsonant(word: String): Boolean {
        val c = word.lastOrNull() ?: return false
        if (c !in '가'..'힣') return false
        return (c - '가') % 28 != 0
    }

    /** "하몽은" / "와인은" / "치즈는" */
    fun topic(word: String) = word + if (hasFinalConsonant(word)) "은" else "는"

    /** "돼지고기로" / "즉석밥으로" / "해산물로"(ㄹ 받침은 "로"). */
    fun ro(word: String): String {
        val c = word.lastOrNull()
        val rieul = c != null && c in '가'..'힣' && (c - '가') % 28 == 8
        return word + if (hasFinalConsonant(word) && !rieul) "으로" else "로"
    }

    private val STOP_WORDS = setOf("추천", "해줘", "주세요", "장보기", "필요해", "사야", "그리고", "용", "거")
}
