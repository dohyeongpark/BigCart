package com.bigcart.ai.harness

/**
 * 예산·기간·인원을 모델보다 먼저 정규식으로 뽑는다.
 * 예) "4인 가족 일주일 장보기 15만원" → budget=150000, days=7, people=4
 */
object ConstraintExtractor {

    fun extract(text: String): Constraints = Constraints(
        budget = extractBudget(text),
        days = extractDays(text),
        people = extractPeople(text),
    )

    // ---------- 예산 ----------
    private val manCheon = Regex("""(\d+)\s*만\s*(\d+)\s*천\s*원?""")
    private val manDecimal = Regex("""(\d+(?:\.\d+)?)\s*만\s*원""")
    private val cheonWon = Regex("""(\d+)\s*천\s*원""")
    private val plainWon = Regex("""(\d{1,3}(?:,\d{3})+|\d+)\s*원""")
    private val koreanMan = Regex("""([일이삼사오육칠팔구십]+)\s*만\s*원""")

    fun extractBudget(text: String): Int? {
        manCheon.find(text)?.let { m ->
            return m.groupValues[1].toInt() * 10_000 + m.groupValues[2].toInt() * 1_000
        }
        manDecimal.find(text)?.let { m ->
            return (m.groupValues[1].toDouble() * 10_000).toInt()
        }
        cheonWon.find(text)?.let { m -> return m.groupValues[1].toInt() * 1_000 }
        koreanMan.find(text)?.let { m -> parseKoreanNumber(m.groupValues[1])?.let { return it * 10_000 } }
        plainWon.find(text)?.let { m ->
            val v = m.groupValues[1].replace(",", "").toLongOrNull() ?: return null
            if (v in 1..Int.MAX_VALUE) return v.toInt()
        }
        return null
    }

    // ---------- 기간(일) ----------
    private val nightsDays = Regex("""(\d+)\s*박\s*(\d+)\s*일""")
    private val weeks = Regex("""(\d+)\s*주(?:일)?(?:간|치|동안)?""")
    private val months = Regex("""(\d+)\s*(?:개월|달)""")
    private val daysRe = Regex("""(\d+)\s*일(?:간|치|동안|분)?""")

    fun extractDays(text: String): Int? {
        nightsDays.find(text)?.let { return it.groupValues[2].toInt() }
        if (Regex("""일주일|한\s*주""").containsMatchIn(text)) return 7
        if (Regex("""보름""").containsMatchIn(text)) return 15
        if (Regex("""한\s*달""").containsMatchIn(text)) return 30
        weeks.find(text)?.let { return it.groupValues[1].toInt() * 7 }
        months.find(text)?.let { return it.groupValues[1].toInt() * 30 }
        if (Regex("""하루""").containsMatchIn(text)) return 1
        daysRe.find(text)?.let { return it.groupValues[1].toInt() }
        return null
    }

    // ---------- 인원 ----------
    private val digitPeople = Regex("""(\d+)\s*(?:명|인|사람)""")
    private val wordPeople = Regex("""(한|두|세|네|다섯|여섯|일곱|여덟|아홉|열)\s*(?:명|사람|식구)""")
    private val koreanCount = mapOf(
        "한" to 1, "두" to 2, "세" to 3, "네" to 4, "다섯" to 5,
        "여섯" to 6, "일곱" to 7, "여덟" to 8, "아홉" to 9, "열" to 10,
    )

    fun extractPeople(text: String): Int? {
        digitPeople.find(text)?.let { return it.groupValues[1].toInt() }
        wordPeople.find(text)?.let { return koreanCount[it.groupValues[1]] }
        if (Regex("""혼자|자취|1인""").containsMatchIn(text)) return 1
        if (Regex("""둘이|부부|커플|신혼""").containsMatchIn(text)) return 2
        return null
    }

    /** "오", "십", "이십", "삼십오" 같은 1~99 한자어 수. */
    internal fun parseKoreanNumber(s: String): Int? {
        val digit = mapOf('일' to 1, '이' to 2, '삼' to 3, '사' to 4, '오' to 5, '육' to 6, '칠' to 7, '팔' to 8, '구' to 9)
        if (s.isEmpty()) return null
        val idx = s.indexOf('십')
        if (idx < 0) return if (s.length == 1) digit[s[0]] else null
        val tensPart = s.substring(0, idx)
        val onesPart = s.substring(idx + 1)
        val tens = if (tensPart.isEmpty()) 1 else (if (tensPart.length == 1) digit[tensPart[0]] else null) ?: return null
        val ones = if (onesPart.isEmpty()) 0 else (if (onesPart.length == 1) digit[onesPart[0]] else null) ?: return null
        return tens * 10 + ones
    }
}
