package com.bigcart.shopper.receipt

/**
 * OCR 결과에서 개인정보(회원번호·카드번호·승인번호)를 분석 전에 빼는 규칙. 순수 Kotlin.
 *
 * - 라벨 줄 제거: "회원번호", "카드번호", "승인번호", "MEMBER NO" 같은 글자가 있는 줄은 통째로 버린다.
 * - 긴 숫자 가림: 하이픈·별표를 포함해 숫자(또는 별표)가 [SENSITIVE_DIGITS] 개 이상 이어지면 [MASK] 로 바꾼다.
 *   상품코드(4~7자리)·금액(쉼표 구분)·전화번호(8자리)는 남고, 회원번호(11~12자리)·카드번호(13~19자리)는 가려진다.
 *   숫자 사이 공백은 이어 보지 않는다(코스트코 품목 줄 "174953 1 44490 44,490" 이 한 덩어리로 가려지지 않게).
 *
 * 영수증 분석은 항상 [scrub] 결과만 쓴다. 회원권 뒷면 인증만 회원번호 형식을 확인하므로 [MembershipCardVerifier] 가
 * 가리기 전에 [findMemberNumber] 로 한 번 읽는다. 전체 번호는 본인이 카드와 비교하는 확인 화면에만 보여 주고, 그 밖에는 가린 값만 쓴다.
 */
object OcrPrivacy {
    const val MASK = "###"
    const val SENSITIVE_DIGITS = 9

    private val LABELS = listOf("회원번호", "카드번호", "승인번호", "MEMBERNO", "MEMBER#", "CARDNO", "카드NO", "회원NO")
    private val LONG_NUMBER = Regex("""(?<![0-9*])[0-9*][0-9*\-]{7,}[0-9*](?![0-9*])""")

    /** 코스트코 회원번호 숫자열: 11~12자리(실물 카드는 11자리). 4자리마다 띄어 찍히기도 한다. 종류 글자 읽기도 이 패턴을 쓴다. */
    const val MEMBER_NUMBER_RUN = """\d[\d \-]{9,16}\d"""
    private val MEMBER_NUMBER = Regex("""(?<!\d)($MEMBER_NUMBER_RUN)(?!\d)""")
    val MEMBER_NUMBER_DIGITS = 11..12

    /** 줄 하나에 개인정보 라벨이 있으면 true. */
    fun hasSensitiveLabel(text: String): Boolean {
        val n = text.replace(" ", "").uppercase()
        return LABELS.any { it in n }
    }

    /** 긴 숫자를 [MASK] 로 바꾼다. */
    fun maskNumbers(text: String): String = LONG_NUMBER.replace(text) { m ->
        if (m.value.count { it.isDigit() || it == '*' } >= SENSITIVE_DIGITS) MASK else m.value
    }

    /** 라벨 줄을 빼고, 남은 줄의 긴 숫자를 가린다. 가린 뒤 비어 버린 줄도 뺀다. */
    fun scrub(rows: List<OcrRow>): List<OcrRow> = rows
        .filterNot { hasSensitiveLabel(it.text) }
        .map { it.copy(text = maskNumbers(it.text)) }
        .filter { it.text.replace(MASK, "").isNotBlank() }

    fun scrubPhotos(photos: List<List<OcrRow>>): List<List<OcrRow>> = photos.map(::scrub)

    /** 줄에서 회원번호(11~12자리)를 찾는다. 공백·하이픈은 무시한다. 없으면 null. */
    fun findMemberNumber(text: String): MemberNumber? = MEMBER_NUMBER.findAll(text)
        .map { it.value.filter(Char::isDigit) }
        .firstOrNull { it.length in MEMBER_NUMBER_DIGITS }
        ?.let(::MemberNumber)
}

/**
 * 회원번호. 기기 메모리에서 형식 확인과 본인 확인 화면에만 쓰고 저장·전송하지 않는다.
 * 로그·문자열로 새지 않게 [toString] 은 가린 값을 돌려준다.
 */
class MemberNumber(private val digits: String) {
    /** 끝 2자리만 남긴 표시용 값. 예: "●●●● ●●●● ●●00". */
    val masked: String get() = ("●".repeat(digits.length - 2) + digits.takeLast(2)).chunked(4).joinToString(" ")
    /** 가리지 않은 번호. 본인이 카드와 비교하는 "멤버십 정보 확인" 화면에서만 쓴다. 예: "9123 4567 8900". */
    val full: String get() = digits.chunked(4).joinToString(" ")
    val length: Int get() = digits.length
    override fun toString(): String = masked
}
