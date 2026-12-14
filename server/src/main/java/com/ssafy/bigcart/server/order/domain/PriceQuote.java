package com.ssafy.bigcart.server.order.domain;

import java.math.BigDecimal;

/**
 * 주문서 금액 계산 결과. orders 테이블의 같은 이름 컬럼에 그대로 저장한다.
 * feeRate·discountRate·surchargeApplied 는 주문 시점 값을 복사해 두기 위한 것이다.
 *
 * @param itemAmount       상품 금액 = Σ(단가 × 수량)
 * @param fee              대행 수수료
 * @param deliveryFee      배송비
 * @param approvedAmount   결제 예정 금액 = 상품 금액 + 대행 수수료 + 배송비 (주문 시 모의 승인)
 * @param feeRate          적용한 수수료율
 * @param discountRate     적용한 등급 할인율
 * @param surchargeApplied 할증 배송비를 적용했는지
 */
public record PriceQuote(
        int itemAmount,
        int fee,
        int deliveryFee,
        int approvedAmount,
        BigDecimal feeRate,
        BigDecimal discountRate,
        boolean surchargeApplied) {
}
