package com.bigcart.customer.data.groupbuy

import com.bigcart.core.network.dto.ProductDto

/**
 * 상품명에서 찾은 "숫자 x 숫자" 묶음 규격.
 * @param text 상품명에 적힌 그대로의 규격. 예) "120g x 30개"
 * @param count 나눌 수 있는 낱개 수. 예) 30
 */
data class BundleSpec(val text: String, val count: Int)

/** x 를 뺀 글자(g·ml·개·롤·팩…). x 는 곱하기 표시라 단위에 넣지 않는다. */
private const val UNIT = "[A-WYZa-wyz가-힣]{0,5}"

/** "120g x 30개", "2L x 6 x 6팩", "205gx8", "400G X 6" 처럼 숫자(+단위) 뒤에 x 숫자(+단위)가 한 번 이상 오는 부분. */
private val BUNDLE = Regex("""\d+(?:[.,]\d+)*\s?$UNIT(?:\s*[)）]?\s*[xX×*]\s*\d+$UNIT)+""")
private val FACTOR = Regex("""[xX×*]\s*(\d+)($UNIT)""")

/** 개수가 아니라 길이·무게·부피인 단위. "30cm x 75m x 2" 의 75m 는 개수로 세지 않는다. */
private val MEASURE_UNITS = setOf("m", "cm", "mm", "g", "kg", "mg", "l", "ml")

/**
 * 소분 구매에서 고를 수 있는 상품이면 묶음 규격, 아니면 null.
 * 첫 숫자는 낱개 하나의 크기로 보고, 뒤에 곱해진 숫자를 모두 곱해 낱개 수를 구한다(2L x 6 x 6팩 → 36개).
 * null 인 경우: 형식이 없음 / 낱개가 1개뿐 / 규격이 다른 상품이 섞임(2L x 24 + 500ml x 40, 개당 가격을 정할 수 없음).
 * TODO(B-서버): 묶음 수량을 서버가 상품 필드로 주면 이 함수 대신 그 값을 쓴다. TODO(명세 9장)
 */
fun parseBundleSpec(productName: String): BundleSpec? {
    if ('+' in productName) return null
    val match = BUNDLE.findAll(productName).toList().singleOrNull() ?: return null
    val count = FACTOR.findAll(match.value)
        .filter { it.groupValues[2].lowercase() !in MEASURE_UNITS }
        .fold(1) { acc, f -> acc * f.groupValues[1].toInt() }
    return if (count >= 2) BundleSpec(match.value.trim(), count) else null
}

/** 상품 API 의 상품 → 소분 상품. "숫자 x 숫자" 형식이 아니면 null(고를 수 없음). */
fun ProductDto.toSplitProductOrNull(unitPriceOf: (bundlePrice: Int, bundleCount: Int) -> Int): SplitProduct? {
    val spec = parseBundleSpec(name) ?: return null
    return SplitProduct(id, name, spec.text, price, spec.count, unitPriceOf(price, spec.count))
}
