package com.bigcart.shopper.membership

import com.bigcart.shopper.receipt.OcrPrivacy
import com.bigcart.shopper.receipt.OcrRow

/**
 * 회원권 사진과 함께 서버에 올리는 ML Kit 추출 글자(관리자 심사 참고용). 순수 Kotlin.
 *
 * 2026-12-17 사용자 결정으로 회원권 사진·회원번호·이름을 서버에 올린다(관리자가 사진과 대조해 승인).
 * 회원번호(12자리)와 이름은 그대로 두고, 그 밖의 긴 숫자(9자리 이상, 예: 신용카드 번호)는 [OcrPrivacy.MASK] 로 가린다.
 * 숫자 사이를 띄어 찍은 회원번호("1234 5678 9012")는 덩어리마다 4자리라 가려지지 않는다.
 */
object MembershipOcrText {
    /** 서버로 보내는 글자 수 상한(관리자 화면 표시용으로 충분하다). */
    const val MAX_LENGTH = 1000

    private val LONG_NUMBER = Regex("""(?<![0-9])[0-9][0-9\-]{7,}[0-9](?![0-9])""")

    /** 줄마다 한 줄로 이어 붙인 글자. 빈 줄은 뺀다. */
    fun build(rows: List<OcrRow>): String = rows
        .map { mask(it.text).trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
        .take(MAX_LENGTH)

    /** 회원번호(숫자 12자리)가 아닌 긴 숫자만 가린다. */
    fun mask(text: String): String = LONG_NUMBER.replace(text) { m ->
        val digits = m.value.count(Char::isDigit)
        if (digits == OcrPrivacy.MEMBER_NUMBER_DIGITS || digits < OcrPrivacy.SENSITIVE_DIGITS) m.value else OcrPrivacy.MASK
    }
}
