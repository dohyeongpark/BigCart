package com.bigcart.customer.data.groupbuy

import com.bigcart.core.network.dto.ProductDto

/**
 * 상품명에서 찾은 "숫자 x 숫자" 묶음 규격.
 * @param text 상품명에 적힌 그대로의 규격. 예) "120g x 30개"
 * @param count 나눌 수 있는 개수(마지막 x 뒤의 숫자). 예) 30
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
 * 나누는 개수는 마지막 x 뒤의 숫자다(2026-12-22 결정). 250 x 12 → 12개, 500ml x 40 x 2팩 → 2개(하나가 40병짜리 팩).
 * null 인 경우: 형식이 없음 / 마지막 숫자가 1 / 규격이 다른 상품이 섞임(2L x 24 + 500ml x 40, 개당 가격을 정할 수 없음).
 * 실제 서버는 상품마다 정해 둔 값(product.share_unit_count)을 준다. 이 함수는 서버 없이 볼 때(가짜 저장소)만 쓴다.
 */
fun parseBundleSpec(productName: String): BundleSpec? {
    if ('+' in productName) return null
    val match = BUNDLE.findAll(productName).toList().singleOrNull() ?: return null
    val count = FACTOR.findAll(match.value)
        .lastOrNull { it.groupValues[2].lowercase() !in MEASURE_UNITS }
        ?.groupValues?.get(1)?.toInt() ?: return null
    return if (count >= 2) BundleSpec(match.value.trim(), count) else null
}

/** 상품 API 의 상품 → 소분 상품. "숫자 x 숫자" 형식이 아니면 null(고를 수 없음). */
fun ProductDto.toSplitProductOrNull(unitPriceOf: (bundlePrice: Int, bundleCount: Int) -> Int): SplitProduct? {
    val spec = parseBundleSpec(name) ?: return null
    return SplitProduct(id, name, spec.text, price, spec.count, unitPriceOf(price, spec.count), category, imageUrl, orderCount)
}
