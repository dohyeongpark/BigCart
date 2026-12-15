package com.bigcart.shopper.receipt

/*
 * A03 영수증 대조(기기, 순수 Kotlin). 명세 4장 A03 ③-3·5:
 *  OCR 글자 조각을 줄로 묶고 → 품목·수량·금액 줄과 합계 줄을 찾아 → 주문 품목과 이름 유사도·수량으로 대조하고
 *  → 품목·가격·합계 줄이 있는 세로 구간만 잘라낼 영역으로 돌려준다(회원번호·카드번호가 있는 위·아래는 제외).
 * 매장 가격은 앱 가격과 다를 수 있어 대조 기준은 이름·수량이고, 금액은 참고로만 보여 준다.
 * 서버는 대조하지 않는다(일치 수·인식 합계를 기록만 한다).
 */

/** OCR 글자 조각 하나(ML Kit Text.Line). 좌표는 사진 픽셀. */
data class OcrFragment(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerY: Int get() = (top + bottom) / 2
    val height: Int get() = bottom - top
}

/** 같은 높이의 조각을 왼쪽부터 이어 붙인 한 줄. */
data class OcrRow(val text: String, val top: Int, val bottom: Int)

/** 품목 줄로 읽은 결과. [quantity]·[amount] 는 못 읽으면 null. */
data class ParsedRow(val name: String, val quantity: Int?, val amount: Int?)

/** 대조 대상 주문 품목(품절 제외). [orderAmount] 는 서버가 준 단가 × 수량. */
data class OrderLineInput(val orderItemId: Long, val name: String, val quantity: Int, val orderAmount: Int)

/** 주문 품목 하나의 대조 결과. 영수증에서 못 찾았으면 [found] 가 false. */
data class MatchedLine(
    val orderItemId: Long,
    val name: String,
    val quantity: Int,
    val orderAmount: Int,
    val found: Boolean,
    val recognizedQuantity: Int?,
    val recognizedAmount: Int?,
    val matched: Boolean,
)

/** 사진 [photo](0부터) 에서 잘라낼 세로 구간(픽셀). */
data class CropBand(val photo: Int, val top: Int, val bottom: Int)

data class ReceiptMatch(
    val lines: List<MatchedLine>,
    /** 영수증 합계 줄의 금액. 합계 줄을 못 찾았으면 null(사진이 더 필요). */
    val recognizedTotal: Int?,
    val crops: List<CropBand>,
) {
    val matchedCount: Int get() = lines.count { it.matched }
}

object ReceiptMatcher {
    /** 이름 유사도가 이 값 이상이면 같은 품목으로 본다. */
    const val NAME_THRESHOLD = 0.5

    private val TOTAL_WORDS = listOf("합계", "총액", "결제금액", "받을금액", "총구매", "TOTAL")
    private val TAX_WORDS = listOf("부가세", "과세", "면세", "세액", "VAT", "공급가")
    private val NUMBER = Regex("""^\d{1,3}([,.]\d{3})+$|^\d+$""")

    /**
     * [photos] 사진별 OCR 조각(위→아래 순서로 찍은 사진), [items] 대조할 주문 품목.
     */
    fun match(photos: List<List<OcrFragment>>, items: List<OrderLineInput>): ReceiptMatch {
        val rowsByPhoto = dropOverlap(photos.map { groupRows(it) })

        // 합계 줄: 세금 줄을 빼고 마지막 것(합계 → 결제금액 순으로 나오면 결제금액)을 쓴다.
        var total: Int? = null
        var totalAt: Pair<Int, OcrRow>? = null
        rowsByPhoto.forEachIndexed { p, rows ->
            rows.forEach { row ->
                if (isTotalRow(row.text)) parse(row.text).amount?.let { total = it; totalAt = p to row }
            }
        }

        // 품목 후보 줄: 금액이 있고 이름이 있는, 첫 합계 줄 위의 줄.
        val candidates = mutableListOf<Triple<Int, OcrRow, ParsedRow>>()
        run scan@{
            rowsByPhoto.forEachIndexed { p, rows ->
                rows.forEach { row ->
                    if (isTotalRow(row.text)) return@scan
                    if (isTaxRow(row.text)) return@forEach
                    val parsed = parse(row.text)
                    if (parsed.amount != null && letters(parsed.name) >= 2) candidates += Triple(p, row, parsed)
                }
            }
        }

        // 이름 유사도가 높은 쌍부터 하나씩 짝짓는다(한 줄은 한 품목에만).
        val pairs = items.flatMapIndexed { i, item ->
            candidates.mapIndexed { c, cand -> Triple(i, c, similarity(item.name, cand.third.name)) }
        }.filter { it.third >= NAME_THRESHOLD }.sortedByDescending { it.third }
        val itemToCand = mutableMapOf<Int, Int>()
        val usedCand = mutableSetOf<Int>()
        pairs.forEach { (i, c, _) -> if (i !in itemToCand && c !in usedCand) { itemToCand[i] = c; usedCand += c } }

        val lines = items.mapIndexed { i, item ->
            val cand = itemToCand[i]?.let { candidates[it].third }
            MatchedLine(
                orderItemId = item.orderItemId, name = item.name, quantity = item.quantity, orderAmount = item.orderAmount,
                found = cand != null,
                recognizedQuantity = cand?.quantity,
                recognizedAmount = cand?.amount,
                // 수량을 못 읽었으면 이름만으로 일치로 본다(1개짜리 줄은 수량을 안 찍는 영수증이 많다).
                matched = cand != null && (cand.quantity == null || cand.quantity == item.quantity),
            )
        }

        val bandRows = candidates.map { it.first to it.second } + listOfNotNull(totalAt)
        return ReceiptMatch(lines, total, cropBands(bandRows))
    }

    /** 조각을 세로 중심이 가까운 것끼리 한 줄로 묶고, 줄 안에서는 왼쪽부터 잇는다. */
    fun groupRows(fragments: List<OcrFragment>): List<OcrRow> {
        val rows = mutableListOf<MutableList<OcrFragment>>()
        fragments.filter { it.text.isNotBlank() }.sortedBy { it.centerY }.forEach { f ->
            val row = rows.lastOrNull()
            val rowCenter = row?.let { r -> r.sumOf { it.centerY } / r.size }
            val rowHeight = row?.maxOf { it.height } ?: 0
            if (row != null && rowCenter != null && kotlin.math.abs(f.centerY - rowCenter) <= maxOf(f.height, rowHeight) / 2) row += f
            else rows += mutableListOf(f)
        }
        return rows.map { r ->
            OcrRow(r.sortedBy { it.left }.joinToString(" ") { it.text.trim() }, r.minOf { it.top }, r.maxOf { it.bottom })
        }
    }

    /**
     * 이어 찍은 사진은 한 줄 정도 겹친다. 다음 사진 첫머리(3줄 이내)에서 앞 사진 끝 3줄과 같은 글자인 줄은 뺀다.
     */
    fun dropOverlap(photos: List<List<OcrRow>>): List<List<OcrRow>> = photos.mapIndexed { p, rows ->
        if (p == 0) return@mapIndexed rows
        val prevTail = photos[p - 1].takeLast(OVERLAP_ROWS).map { normalize(it.text) }.toSet()
        var skip = 0
        while (skip < minOf(OVERLAP_ROWS, rows.size) && normalize(rows[skip].text) in prevTail) skip++
        rows.drop(skip)
    }

    /**
     * 한 줄을 이름·수량·금액으로 나눈다. 예: "123456 우유 2.3L 3,990 2 7,980" → 이름 "우유 2.3L", 수량 2, 금액 7980.
     * 맨 끝 숫자(100 이상)가 금액, 그 바로 앞의 1~99 정수가 수량. 앞쪽 5자리 이상 숫자(상품 코드)와 숫자만 있는 토큰은 이름에서 뺀다.
     */
    fun parse(text: String): ParsedRow {
        val tokens = text.split(Regex("""\s+""")).map { it.trim('*', '#', '원', '₩') }.filter { it.isNotEmpty() }
        val amountIdx = tokens.indexOfLast { isAmount(it) }
        val amount = tokens.getOrNull(amountIdx)?.let(::toInt)
        val qtyToken = tokens.getOrNull(amountIdx - 1)
        val quantity = qtyToken?.takeIf { amountIdx > 0 && it.all(Char::isDigit) && it.length <= 2 }?.toInt()?.takeIf { it in 1..99 }
        val nameTokens = (if (amountIdx >= 0) tokens.take(amountIdx) else tokens).filterNot { isNumber(it) }
        return ParsedRow(nameTokens.joinToString(" "), quantity, amount)
    }

    fun isTotalRow(text: String): Boolean {
        val n = text.replace(" ", "").uppercase()
        return TOTAL_WORDS.any { it in n } && !isTaxRow(text)
    }

    private fun isTaxRow(text: String): Boolean {
        val n = text.replace(" ", "").uppercase()
        return TAX_WORDS.any { it in n }
    }

    /**
     * 이름 유사도(0~1). 공백·기호를 지우고 한쪽이 다른 쪽을 포함하면 1, 아니면 글자 2개씩 묶음의 Dice 계수.
     * 영수증은 이름을 줄여 찍는 경우가 많아 포함 관계를 우선한다.
     */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.length < 2 || y.length < 2) return 0.0
        if (x in y || y in x) return 1.0
        val bx = x.windowed(2)
        val by = y.windowed(2).toMutableList()
        var common = 0
        bx.forEach { g -> if (by.remove(g)) common++ }
        return 2.0 * common / (bx.size + y.length - 1)
    }

    /** 사진별로 품목·합계 줄을 덮는 세로 구간. 위아래로 줄 높이 절반만큼 여유를 둔다. */
    private fun cropBands(rows: List<Pair<Int, OcrRow>>): List<CropBand> =
        rows.groupBy { it.first }.toSortedMap().map { (p, list) ->
            val pad = list.map { it.second.bottom - it.second.top }.sorted()[list.size / 2] / 2
            CropBand(p, (list.minOf { it.second.top } - pad).coerceAtLeast(0), list.maxOf { it.second.bottom } + pad)
        }

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun letters(s: String) = s.count { it.isLetter() }
    private fun isNumber(t: String) = NUMBER.matches(t)

    /** 금액 토큰: 100 이상이고, 쉼표·점 구분이 없으면 5자리 이하(6자리 이상 맨숫자는 상품 코드로 본다). */
    private fun isAmount(t: String) =
        isNumber(t) && toInt(t) >= MIN_AMOUNT && (t.any { it == ',' || it == '.' } || t.length <= MAX_PLAIN_AMOUNT_DIGITS)
    private fun toInt(t: String) = t.filter(Char::isDigit).toIntOrNull() ?: 0

    private const val OVERLAP_ROWS = 3
    private const val MIN_AMOUNT = 100
    private const val MAX_PLAIN_AMOUNT_DIGITS = 5
}
