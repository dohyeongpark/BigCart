package com.ssafy.bigcart.server.order.domain;

/**
 * 품절 환불 계산 결과. orders.refund_amount / final_amount 에 저장한다.
 *
 * @param refundAmount 환불액
 * @param finalAmount  최종 결제 금액 = 결제 예정 금액 − 환불액
 * @param allSoldOut   전 품목 품절이면 true (서버가 주문을 ALL_SOLD_OUT 으로 자동 취소해야 한다)
 */
public record RefundResult(int refundAmount, int finalAmount, boolean allSoldOut) {
}
