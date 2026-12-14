package com.ssafy.bigcart.server.order.domain;

import java.util.List;
import java.util.Objects;

/**
 * 품절 환불 계산 (명세서 5장 "금액 규칙", "장바구니·주문").
 *
 * <pre>
 * 일부 품절   : 환불액 = 품절 품목 금액 합, 최종 결제 금액 = 결제 예정 금액 − 환불액
 * 전 품목 품절 : 수수료·배송비까지 전액 환불, 최종 결제 금액 = 0
 * </pre>
 *
 * 일부 품절 때 수수료와 배송비는 다시 계산하지 않는다 (명세대로 품절 품목 금액만 환불, 2026-12-14 확정).
 */
public class RefundCalculator {

    /**
     * 환불액과 최종 결제 금액을 계산한다.
     *
     * @param approvedAmount 주문 때 승인한 결제 예정 금액 (orders.approved_amount)
     * @param items          주문의 모든 품목과 품절 여부
     * @throws IllegalArgumentException 품목이 없거나, 환불액이 승인 금액을 넘을 때
     */
    public RefundResult calculate(int approvedAmount, List<RefundItem> items) {
        Objects.requireNonNull(items, "items");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("주문 품목이 없습니다");
        }
        if (approvedAmount < 0) {
            throw new IllegalArgumentException("승인 금액은 0 이상이어야 합니다: " + approvedAmount);
        }

        boolean allSoldOut = items.stream().allMatch(RefundItem::soldOut);
        if (allSoldOut) {
            return new RefundResult(approvedAmount, 0, true);
        }

        int refund = 0;
        for (RefundItem item : items) {
            if (item.soldOut()) {
                refund = Math.addExact(refund, item.amount());
            }
        }
        if (refund > approvedAmount) {
            throw new IllegalArgumentException("환불액이 승인 금액보다 큽니다: " + refund + " > " + approvedAmount);
        }
        return new RefundResult(refund, approvedAmount - refund, false);
    }
}
