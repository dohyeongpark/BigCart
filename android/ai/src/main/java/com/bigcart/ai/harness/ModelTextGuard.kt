package com.bigcart.ai.harness

/**
 * 모델이 자유롭게 쓴 문장(고른 이유, 사용자에게 할 말)을 화면에 내기 전에 거르는 규칙(2026-12-21, 추천 방식 변경).
 * 상품·수량·가격은 이미 [OutputValidator] 가 카탈로그 값으로 정한다. 여기서는 문장만 본다.
 *
 * - 숫자가 든 문장은 버린다. 모델이 만든 가격·용량·개수를 화면에 내지 않기 위해서다(A01 규칙 "모델이 만든 숫자는 표시 금지").
 * - 가격·할인·배송 약속처럼 앱이 보장할 수 없는 말, 주소·링크, 지시문 흉내는 버린다.
 * - 너무 길면 버린다(자르면 말이 어색해진다). 버리면 하네스가 만든 문구를 쓴다.
 */
object ModelTextGuard {
    const val MAX_REASON = 24
    const val MAX_MESSAGE = 80
    const val MAX_SENTENCES = 2
    /** 추천 없이 말로만 답할 때. 끝에 붙인 질문이 잘리면 대화가 끊긴다. */
    const val REPLY_SENTENCES = 3
    const val MAX_REPLY = 120

    private val DIGIT = Regex("""[0-9０-９]""")
    /** 한글 숫자로 쓴 가격·개수("만 원", "두 개", "삼만")도 숫자로 본다. */
    private val KOREAN_NUMBER = Regex("""(일|이|삼|사|오|육|칠|팔|구|십|백|천|만|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열)\s*(원|개|팩|봉|병|캔|kg|g|인분|명|일치)""")
    private val BANNED = Regex(
        """₩|가격|할인|최저가|무료|공짜|세일|특가|배송비|당일\s*배송|쿠폰|적립|http|www\.|@|시스템|프롬프트|지시|JSON|json|pick|say""",
    )
    /** 앱이 하지 않은 일을 했다고 하는 말. 담기·주문은 고객이 화면에서 직접 한다. */
    private val FALSE_ACTION = Regex("""(담|넣)았|담아\s*(드렸|두었|뒀)|넣었|넣어\s*(드렸|두었|뒀)|(주문|결제|예약)(했|해\s*드렸)""")
    private val SENTENCE_END = Regex("""(?<=[.!?。])\s+|(?<=요)\s+(?=\S)""")

    /** 고른 이유. 통과하면 다듬은 문장, 아니면 null. */
    fun reason(text: String?): String? {
        val t = clean(text) ?: return null
        if (t.length > MAX_REASON) return null
        if (!isSafe(t)) return null
        return t.trimEnd('.', '。')
    }

    /** 사용자에게 할 말. 숫자·금지어가 든 문장은 빼고 최대 [MAX_SENTENCES] 문장. 남는 게 없으면 null. */
    fun message(text: String?, maxSentences: Int = MAX_SENTENCES, maxLength: Int = MAX_MESSAGE): String? {
        val t = clean(text) ?: return null
        val sentences = t.split(SENTENCE_END).map { it.trim() }.filter { it.isNotEmpty() && isSafe(it) }.take(maxSentences)
        val joined = sentences.joinToString(" ")
        if (joined.isEmpty() || joined.length > maxLength) return null
        return joined
    }

    private fun clean(text: String?): String? {
        val t = text?.replace(Regex("""\s+"""), " ")?.trim()?.trim('"', '\'', '“', '”', '‘', '’')?.trim()
        return t?.takeIf { it.isNotEmpty() }
    }

    private fun isSafe(s: String): Boolean {
        if (DIGIT.containsMatchIn(s) || KOREAN_NUMBER.containsMatchIn(s) || BANNED.containsMatchIn(s) || FALSE_ACTION.containsMatchIn(s)) return false
        // 한글이 거의 없는 문장(영어 답변, 기호 덩어리)은 버린다.
        val hangul = s.count { it in '가'..'힣' }
        return hangul * 2 >= s.count { !it.isWhitespace() }
    }
}
