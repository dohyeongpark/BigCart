package com.bigcart.shopper.receipt

import java.time.LocalDate
import java.time.LocalTime

/*
 * A03 영수증 내용 읽기(기기, 순수 Kotlin). 줄로 묶은 OCR 결과에서
 *  구매 날짜·시간, 상품 목록(이름·개수·단가·금액, 할인 줄 구분), 합계 금액을 뽑는다.
 * 입력은 항상 OcrPrivacy.scrub 를 거친 줄이다(회원번호·카드번호는 분석하지 않는다).
 *
 * 코스트코 영수증은 품목 하나가 두 줄이다(docs/ocr_test/reciept 예시 9장 기준).
 *   상품명 줄:   "KS프리미엄화장지"
 *   숫자 줄:     "1083867  1  19990  19,990 T"   (상품코드, 개수, 단가, 금액, 과세 표시 T)
 *   OCR 이 "7,490" 을 "7, 490" 으로 띄어 읽기도 해서 숫자를 보기 전에 붙인다(joinSplitNumbers).
 *   개수 표기:   "665340  1x  13,790  13,790 T" 처럼 x 가 붙기도 한다.
 *   할인 줄:     "****지사 쿠폰" / "CPN" 다음 상품명 줄과 "015956 1 1000 1,000-" 처럼 금액 뒤에 - 가 붙는다.
 *   합계:        "합계 (VAT 포함) 179,480", 취소 영수증은 "합계 44,060-".
 * 다른 매장처럼 이름·개수·금액이 한 줄에 찍힌 영수증도 읽는다("112233 우유 2.3L 2 7,980").
 */

/** 영수증 품목 한 줄. [discount] 면 쿠폰·할인 줄이고 [amount] 는 음수. */
data class ReceiptItem(
    val name: String,
    val quantity: Int?,
    val unitPrice: Int?,
    val amount: Int,
    val discount: Boolean,
)

data class ParsedReceipt(
    val date: LocalDate?,
    val time: LocalTime?,
    /** 상품·할인 줄(영수증 순서). */
    val items: List<ReceiptItem>,
    /** 합계 줄 금액. 못 찾으면 null. */
    val total: Int?,
    /** "(Sub-총상품수 : 5) 97850", "상품수 소계 : 3" 의 상품 수·소계. 여러 번 나오면 마지막 값. */
    val subtotalCount: Int?,
    val subtotal: Int?,
) {
    /** 할인 줄을 뺀 상품 줄. */
    val products: List<ReceiptItem> get() = items.filterNot { it.discount }
    val discountAmount: Int get() = items.filter { it.discount }.sumOf { -it.amount }
}

object ReceiptParser {
    private val TOTAL_WORDS = listOf("합계", "총액", "결제금액", "받을금액", "총구매", "TOTAL")
    private val TAX_WORDS = listOf("부가세", "과세", "면세", "세액", "VAT", "공급가")
    /** 합계·품목으로 보지 않는 요약·안내 줄. */
    private val SUMMARY_WORDS = listOf("상품수", "소계", "SUB-", "SUB총", "COUPON", "쿠폰", "할인합계", "거스름", "포인트")
    /** 할인·취소 표시 줄(다음 줄이 할인 대상 상품명). 품목 이름으로 쓰지 않는다. */
    private val MARKER = Regex("""^[*#\s]*(\S*\s*(지사\s*)?쿠폰|CPN|취소|MC\s*ON.*|판매)\s*$""", RegexOption.IGNORE_CASE)
    /** 합계 줄의 "(VAT 포함)". "포합" 처럼 끝 글자를 잘못 읽어도 세금 줄로 보지 않는다. */
    private val VAT_INCLUDED = Regex("""\(?VAT포.\)?""")
    private val NUM_TOKEN = Regex("""^\d[\d,.]*$""")
    private val SPLIT_NUMBER = Regex("""(?<![\d,.])\d{1,3}(?:\s*[,.]\s*\d{3})+(?!\d)""")
    private val QTY_TOKEN = Regex("""^(\d{1,2})\s*[xX×%*]$""")

    private val DATE = Regex("""(20\d{2})\s*[./\-년]\s*(\d{1,2})\s*[./\-월]\s*(\d{1,2})""")
    private val SHORT_DATE = Regex("""(?<![\d/.])(\d{2})[./](\d{2})[./](\d{2})(?![\d/.])""")
    private val TIME = Regex("""(?<!\d)([01]?\d|2[0-3])\s*:\s*([0-5]\d)(?:\s*:\s*([0-5]\d))?(?!\d)""")
    /** 날짜처럼 보여도 구매 시각이 아닌 줄(회원 만기, 가입 연월). */
    private val NOT_PURCHASE_DATE = listOf("만기", "유효", "SINCE", "가입")
    private val SUBTOTAL = Regex("""상\s*품\s*수\s*(?:소\s*계)?\s*[:：]?\s*(\d{1,3})\s*\)?\s*([\d,]{3,})?""")

    /** [photos] 사진별 줄(위→아래, 겹친 줄 제거·개인정보 제거 후). */
    fun parse(photos: List<List<OcrRow>>): ParsedReceipt {
        val rows = photos.flatMapIndexed { p, list -> list.map { p to it.copy(text = joinSplitNumbers(it.text)) } }
        val numberRows = rows.map { parseNumberRow(it.second.text) }

        val items = mutableListOf<ReceiptItem>()
        var total: Int? = null
        var subCount: Int? = null
        var subtotal: Int? = null
        var itemsClosed = false

        rows.forEachIndexed { i, (_, row) ->
            val text = row.text
            SUBTOTAL.find(text.replace("-", " "))?.let { m ->
                subCount = m.groupValues[1].toIntOrNull()
                subtotal = m.groupValues[2].takeIf { it.isNotEmpty() }?.filter(Char::isDigit)?.toIntOrNull() ?: subtotal
                return@forEachIndexed
            }
            if (isTotalRow(text)) {
                lastAmount(text)?.let { total = it }
                itemsClosed = true
                return@forEachIndexed
            }
            if (itemsClosed || isTaxRow(text) || isSummaryRow(text)) return@forEachIndexed

            val num = numberRows[i]
            if (num != null) {
                // 바로 위 줄이 상품명 줄이면 이름으로 쓴다(같은 사진이 아니어도 이어 찍은 순서대로).
                val prev = rows.getOrNull(i - 1)
                val nameRow = prev?.takeIf { numberRows[i - 1] == null && isNameRow(it.second.text) }
                items += ReceiptItem(
                    name = nameRow?.second?.text?.let(::cleanName).orEmpty(),
                    quantity = num.quantity, unitPrice = num.unitPrice,
                    amount = if (num.discount) -num.amount else num.amount, discount = num.discount,
                )
                return@forEachIndexed
            }
            // 한 줄짜리 품목: 다음 줄이 숫자 줄이면 그 줄의 상품명이므로 건너뛴다.
            if (numberRows.getOrNull(i + 1) != null) return@forEachIndexed
            val single = ReceiptMatcher.parse(text)
            if (single.amount != null && single.quantity != null && letters(single.name) >= 2 && !MARKER.matches(text)) {
                val discount = text.trimEnd().trimEnd('T', ' ').endsWith("-")
                items += ReceiptItem(single.name, single.quantity, null, if (discount) -single.amount else single.amount, discount)
            }
        }

        val (date, time) = purchaseDateTime(rows.map { it.second.text })
        return ParsedReceipt(date, time, items, total, subCount, subtotal)
    }

    /** 쉼표 뒤가 벌어진 금액을 붙인다: "7, 490" → "7,490", "1, 234, 500" → "1,234,500". */
    fun joinSplitNumbers(text: String): String = SPLIT_NUMBER.replace(text) { it.value.filterNot(Char::isWhitespace) }

    /** 숫자 줄 읽기 결과. */
    data class NumberRow(val code: String?, val quantity: Int?, val unitPrice: Int?, val amount: Int, val discount: Boolean)

    /**
     * 코스트코 숫자 줄 "상품코드 개수 단가 금액[-][T]" 를 읽는다. 숫자 줄이 아니면 null.
     * 맨 앞 상품코드(4~7자리)는 단가·금액으로 쓰지 않는다.
     * OCR 이 한두 칸을 놓쳐도 읽는다: "코드 단가 금액"(개수 = 금액 ÷ 단가), "개수 단가 금액", "코드 개수 금액", "코드 금액".
     */
    fun parseNumberRow(text: String): NumberRow? {
        var discount = false
        val tokens = joinSplitNumbers(text).trim().trimStart('*', ' ')
            .replace(Regex("""(\d)\s+[xX×%*](?=\s|$)"""), "$1x") // "1 x" → "1x". x 를 % 나 * 로 잘못 읽기도 한다
            .split(Regex("""\s+""")).filter { it.isNotEmpty() }.toMutableList()
        // 끝의 과세 표시·할인 표시를 떼어 낸다: "T", "-T", "-", "19,990T", "1,000-", "2,800-T"
        while (tokens.isNotEmpty()) {
            val last = tokens.last()
            when {
                last.equals("T", true) -> tokens.removeAt(tokens.lastIndex)
                last == "-" || last.equals("-T", true) -> { discount = true; tokens.removeAt(tokens.lastIndex) }
                last.length > 1 && (last.endsWith("T") || last.endsWith("t")) && last[last.length - 2].let { it.isDigit() || it == '-' } ->
                    tokens[tokens.lastIndex] = last.dropLast(1)
                last.length > 1 && last.endsWith("-") -> { discount = true; tokens[tokens.lastIndex] = last.dropLast(1) }
                else -> break
            }
        }
        if (tokens.size !in 2..4) return null
        var qtyFromX: Int? = null
        val values = tokens.map { t ->
            QTY_TOKEN.matchEntire(t)?.let { qtyFromX = it.groupValues[1].toInt(); return@map t.filter(Char::isDigit) }
            if (!NUM_TOKEN.matches(t)) return null
            t
        }
        val ints = values.map { it.filter(Char::isDigit).toIntOrNull() ?: return null }
        val amount = ints.last()
        if (amount < MIN_LINE_AMOUNT) return null
        fun isCode(t: String) = t.all(Char::isDigit) && t.length in 4..7

        return when (values.size) {
            4 -> {
                val qty = ints[1].takeIf { it in 1..99 } ?: return null
                if (!isCode(values[0])) return null
                NumberRow(values[0], qty, ints[2], amount, discount)
            }
            3 -> when {
                !isCode(values[0]) && (qtyFromX != null || ints[0] in 1..99) ->
                    NumberRow(null, ints[0].takeIf { it in 1..99 } ?: return null, ints[1], amount, discount)
                isCode(values[0]) && ints[1] in 1..99 ->
                    NumberRow(values[0], ints[1], amount.takeIf { ints[1] == 1 }, amount, discount)
                // 개수를 놓친 줄: 금액이 단가로 나누어떨어질 때만 개수로 쓴다.
                isCode(values[0]) && ints[1] >= MIN_LINE_AMOUNT && amount % ints[1] == 0 && amount / ints[1] in 1..99 ->
                    NumberRow(values[0], amount / ints[1], ints[1], amount, discount)
                else -> null
            }
            else -> if (isCode(values[0]) && values[1].any { it == ',' || it == '.' }) NumberRow(values[0], null, null, amount, discount) else null
        }
    }

    fun isTotalRow(text: String): Boolean {
        val n = text.replace(" ", "").uppercase()
        if (SUMMARY_WORDS.any { it in n }) return false
        return TOTAL_WORDS.any { it in n } && !isTaxRow(text)
    }

    /** 세금 줄. "합계 (VAT 포함)" 은 세금 줄이 아니라 합계 줄이다. */
    fun isTaxRow(text: String): Boolean {
        val n = text.replace(" ", "").uppercase().replace(VAT_INCLUDED, "")
        return TAX_WORDS.any { it in n }
    }

    private fun isSummaryRow(text: String): Boolean {
        val n = text.replace(" ", "").uppercase()
        return SUMMARY_WORDS.any { it in n }
    }

    private fun isNameRow(text: String): Boolean =
        letters(text) >= 2 && !MARKER.matches(text) && !isTotalRow(text) && !isTaxRow(text) && !isSummaryRow(text) &&
            !OcrPrivacy.MASK.let { it in text }

    /** 상품명 앞뒤 기호를 정리한다. */
    private fun cleanName(text: String) = text.trim().trim('*', '#', ' ')

    /** 줄의 마지막 금액. 끝에 - 가 붙으면 음수(취소·환불 영수증). */
    private fun lastAmount(text: String): Int? {
        val m = Regex("""(\d{1,3}(?:[,.]\d{3})+|\d{3,})\s*(-)?\s*[A-Za-z]?\s*$""").find(text.trim()) ?: return null
        val v = m.groupValues[1].filter(Char::isDigit).toIntOrNull() ?: return null
        return if (m.groupValues[2] == "-") -v else v
    }

    /**
     * 구매 날짜·시간. 회원 만기·가입 연월 줄은 건너뛴다. 날짜가 있는 첫 줄을 쓰고,
     * 시간은 같은 줄에서 먼저 찾고 없으면 바로 아래·위 줄에서 찾는다.
     */
    fun purchaseDateTime(lines: List<String>): Pair<LocalDate?, LocalTime?> {
        lines.forEachIndexed { i, line ->
            val upper = line.uppercase()
            if (NOT_PURCHASE_DATE.any { it in upper }) return@forEachIndexed
            val date = findDate(line) ?: return@forEachIndexed
            val time = findTime(line.replace(DATE, " ").replace(SHORT_DATE, " "))
                ?: lines.getOrNull(i + 1)?.let(::findTime)
                ?: lines.getOrNull(i - 1)?.let(::findTime)
            return date to time
        }
        return null to lines.firstNotNullOfOrNull { l -> findTime(l).takeIf { NOT_PURCHASE_DATE.none { it in l.uppercase() } } }
    }

    private fun findDate(line: String): LocalDate? {
        DATE.findAll(line).forEach { m ->
            val (y, mo, d) = m.destructured
            runCatching { return LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }
        }
        SHORT_DATE.findAll(line).forEach { m ->
            val (y, mo, d) = m.destructured
            runCatching { return LocalDate.of(2000 + y.toInt(), mo.toInt(), d.toInt()) }
        }
        return null
    }

    private fun findTime(line: String): LocalTime? = TIME.find(line)?.let { m ->
        runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt()) }.getOrNull()
    }

    private fun letters(s: String) = s.count { it.isLetter() }

    private const val MIN_LINE_AMOUNT = 100
}
