package com.bigcart.customer.data.fake

/**
 * 가짜 "서버" 대행 수수료. 일반 주문과 소분 구매가 함께 쓴다.
 * 상품 금액의 10% 를 구한 뒤 십의 자리에서 올려 100원 단위로 맞춘다(예: 1,234원 → 1,300원, 1,200원은 그대로).
 * TODO(B-서버): PriceCalculator.fee 는 아직 원 미만 버림이다. 같은 규칙으로 맞춘다.
 */
internal fun fakeServiceFee(itemsAmount: Int): Int = (itemsAmount + 999) / 1000 * 100
