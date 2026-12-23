package com.bigcart.shopper.receipt

import kotlin.math.abs
import kotlin.math.tan

/*
 * A03 영수증 대조(기기, 순수 Kotlin). 명세 4장 A03 ③-3·5:
 *  OCR 글자 조각을 줄로 묶고 → 품목·수량·금액 줄과 합계 줄을 찾아 → 주문 품목과 이름 유사도·수량으로 대조한다.
 * 매장 가격은 앱 가격과 다를 수 있어 대조 기준은 이름·수량이고, 금액은 참고로만 보여 준다.
 * 서버는 대조하지 않는다(일치 수·품목별 금액·인식 합계를 기록만 한다).
 */

/** OCR 글자 조각 하나(ML Kit Text.Line). 좌표는 사진 픽셀. */
data class OcrFragment(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    /** 엔진이 주는 인식 신뢰도(0~1). 모르면 null. 사진 품질(흐림) 판단에 쓴다. */
    val confidence: Float? = null,
    /** 글줄 기울기(도). 오른쪽이 내려가면 양수. 모르면 null. 기울여 찍은 사진의 줄 묶기에 쓴다. */
    val angle: Float? = null,
) {
    val centerX: Int get() = (left + right) / 2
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

data class ReceiptMatch(
    val lines: List<MatchedLine>,
    /** 영수증 합계 줄의 금액. 합계 줄을 못 찾았으면 null(사진이 더 필요). */
    val recognizedTotal: Int?,
    /** 영수증에서 읽은 날짜·시간·상품 목록·합계(개인정보 제거 후). 글자를 하나도 못 읽었으면 null. */
    val receipt: ParsedReceipt? = null,
) {
    val matchedCount: Int get() = lines.count { it.matched }
}

object ReceiptMatcher {
    /** 이름 유사도가 이 값 이상이면 같은 품목으로 본다. */
    const val NAME_THRESHOLD = 0.5

    private val NUMBER = Regex("""^\d{1,3}([,.]\d{3})+$|^\d+$""")

    /**
     * [photos] 사진별 OCR 조각(위→아래 순서로 찍은 사진), [items] 대조할 주문 품목.
     */
    fun match(photos: List<List<OcrFragment>>, items: List<OrderLineInput>): ReceiptMatch {
        // 겹친 줄을 뺀 뒤 개인정보(회원번호·카드번호 줄, 긴 숫자)를 먼저 지우고 나서 분석한다.
        val rowsByPhoto = OcrPrivacy.scrubPhotos(dropOverlap(photos.map { groupRows(it) }))
        val receipt = ReceiptParser.parse(rowsByPhoto)

        // 품목 후보: 할인 줄을 뺀 상품 줄 중 이름을 읽은 것(첫 합계 줄 위).
        val candidates = receipt.products.filter { letters(it.name) >= 2 }

        // 이름 유사도가 높은 쌍부터 하나씩 짝짓는다(한 줄은 한 품목에만).
        val pairs = items.flatMapIndexed { i, item ->
            candidates.mapIndexed { c, cand -> Triple(i, c, similarity(item.name, cand.name)) }
        }.filter { it.third >= NAME_THRESHOLD }.sortedByDescending { it.third }
        val itemToCand = mutableMapOf<Int, Int>()
        val usedCand = mutableSetOf<Int>()
        pairs.forEach { (i, c, _) -> if (i !in itemToCand && c !in usedCand) { itemToCand[i] = c; usedCand += c } }

        val lines = items.mapIndexed { i, item ->
            val first = itemToCand[i]?.let { candidates[it] }
            val cand = first?.let { mergeSplitLines(it, item.quantity, candidates, usedCand) }
            MatchedLine(
                orderItemId = item.orderItemId, name = item.name, quantity = item.quantity, orderAmount = item.orderAmount,
                found = cand != null,
                recognizedQuantity = cand?.quantity,
                recognizedAmount = cand?.amount,
                // 수량을 못 읽었으면 이름만으로 일치로 본다(1개짜리 줄은 수량을 안 찍는 영수증이 많다).
                matched = cand != null && (cand.quantity == null || cand.quantity == item.quantity),
            )
        }

        return ReceiptMatch(lines, receipt.total, receipt.takeIf { rowsByPhoto.any { it.isNotEmpty() } })
    }

    /**
     * 같은 상품을 한 개씩 따로 계산하면 영수증에 같은 이름이 여러 줄 찍힌다.
     * 주문 수량에 모자란 만큼만 아직 안 쓴 같은 이름의 줄을 더해, 다 샀는데 부족하다고 알리지 않게 한다.
     */
    private fun mergeSplitLines(first: ReceiptItem, ordered: Int, candidates: List<ReceiptItem>, used: MutableSet<Int>): ReceiptItem {
        var quantity = first.quantity ?: return first
        var amount = first.amount
        candidates.forEachIndexed { c, other ->
            val more = other.quantity ?: return@forEachIndexed
            if (quantity >= ordered || c in used || normalize(other.name) != normalize(first.name)) return@forEachIndexed
            used += c
            quantity += more
            amount += other.amount
        }
        return first.copy(quantity = quantity, amount = amount)
    }

    /**
     * 조각을 같은 글줄끼리 묶고, 줄 안에서는 왼쪽부터 잇는다. 줄은 위에서 아래 순서다.
     *
     * 손으로 찍은 영수증은 몇 도만 기울어도 오른쪽 끝 금액이 왼쪽 상품명보다 한 줄 아래에 온다.
     * 그래서 그 높이 근처의 기울기([slopeAt])만큼 되돌린 세로 위치로 비교한다.
     * 가로로 겹치는 조각은 위아래 줄이므로 같은 줄로 묶지 않는다.
     */
    fun groupRows(fragments: List<OcrFragment>): List<OcrRow> {
        val frags = fragments.filter { it.text.isNotBlank() }
        if (frags.isEmpty()) return emptyList()
        val originX = frags.minOf { it.left }
        val placed = frags.map { f ->
            val slope = slopeAt(f.centerY, frags)
            Placed(f, slope, f.centerY - slope * (f.centerX - originX), textHeight(f, slope))
        }.sortedBy { it.y }

        val rows = mutableListOf<MutableList<Placed>>()
        placed.forEach { p ->
            val row = rows.takeLast(ROW_LOOKBACK)
                .filter { r -> r.none { overlapsX(it.frag, p.frag) } }
                .map { r -> r to r.minByOrNull { abs(it.frag.centerX - p.frag.centerX) }!! }
                .map { (r, near) -> Triple(r, near, rowGap(near, p)) }
                .filter { (_, near, gap) -> gap <= maxOf(near.height, p.height) / 2 }
                .minByOrNull { it.third }?.first
            if (row != null) row += p else rows += mutableListOf(p)
        }
        return rows.sortedBy { r -> r.sumOf { it.y } / r.size }.map { r ->
            OcrRow(r.sortedBy { it.frag.left }.joinToString(" ") { it.frag.text.trim() }, r.minOf { it.frag.top }, r.maxOf { it.frag.bottom })
        }
    }

    /** 줄 묶기용 조각. [y] 는 기울기를 되돌린 세로 중심, [height] 는 기울어져 늘어난 만큼을 뺀 글자 높이. */
    private class Placed(val frag: OcrFragment, val slope: Double, val y: Double, val height: Double)

    /** 두 조각이 같은 글줄이라고 할 때 남는 세로 차이. */
    private fun rowGap(a: Placed, b: Placed): Double =
        abs(b.frag.centerY - a.frag.centerY - (a.slope + b.slope) / 2 * (b.frag.centerX - a.frag.centerX))

    /**
     * 높이 [y] 근처의 글줄 기울기(오른쪽으로 1px 갈 때 내려가는 px). 비스듬히 찍으면 위와 아래의 기울기가 달라서 가까운 조각을 더 본다.
     * 짧은 조각의 각도는 부정확해서 가로 길이로 무게를 준 중앙값을 쓴다. 엔진이 각도를 안 주면 0.
     */
    private fun slopeAt(y: Int, fragments: List<OcrFragment>): Double {
        val angled = fragments.mapNotNull { f ->
            val angle = f.angle?.takeIf { abs(it) <= MAX_TILT_DEGREES } ?: return@mapNotNull null
            val distance = (f.centerY - y).toDouble() / (f.height * SLOPE_WINDOW_LINES).coerceAtLeast(1)
            tan(Math.toRadians(angle.toDouble())) to (f.right - f.left) / (1 + distance * distance)
        }.sortedBy { it.first }
        val half = angled.sumOf { it.second } / 2
        var sum = 0.0
        return angled.firstOrNull { sum += it.second; sum >= half }?.first ?: 0.0
    }

    private fun textHeight(f: OcrFragment, slope: Double): Double =
        (f.height - abs(slope) * (f.right - f.left)).coerceAtLeast(f.height * MIN_TEXT_HEIGHT_RATIO)

    /** 좁은 쪽 조각의 절반 넘게 가로로 겹치는가. */
    private fun overlapsX(a: OcrFragment, b: OcrFragment): Boolean =
        minOf(a.right, b.right) - maxOf(a.left, b.left) > minOf(a.right - a.left, b.right - b.left) / 2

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

    fun isTotalRow(text: String): Boolean = ReceiptParser.isTotalRow(text)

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

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun letters(s: String) = s.count { it.isLetter() }
    private fun isNumber(t: String) = NUMBER.matches(t)

    /** 금액 토큰: 100 이상이고, 쉼표·점 구분이 없으면 5자리 이하(6자리 이상 맨숫자는 상품 코드로 본다). */
    private fun isAmount(t: String) =
        isNumber(t) && toInt(t) >= MIN_AMOUNT && (t.any { it == ',' || it == '.' } || t.length <= MAX_PLAIN_AMOUNT_DIGITS)
    private fun toInt(t: String) = t.filter(Char::isDigit).toIntOrNull() ?: 0

    private const val OVERLAP_ROWS = 3
    /** 새 조각을 붙여 볼 최근 줄 수. */
    private const val ROW_LOOKBACK = 4
    /** 이보다 크게 기운 각도는 세로로 찍힌 글자나 잘못 읽은 값으로 보고 쓰지 않는다. */
    private const val MAX_TILT_DEGREES = 30f
    private const val SLOPE_WINDOW_LINES = 5
    private const val MIN_TEXT_HEIGHT_RATIO = 0.4
    private const val MIN_AMOUNT = 100
    private const val MAX_PLAIN_AMOUNT_DIGITS = 5
}
