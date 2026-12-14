package com.ssafy.bigcart.server.order.domain;

/**
 * 환불 계산용 품목 한 줄 (order_item 의 단가·수량·품절 여부).
 *
 * @param unitPrice 주문 시점 단가 (원)
 * @param quantity  수량
 * @param soldOut   품절(SOLD_OUT) 이면 true
 */
public record RefundItem(int unitPrice, int quantity, boolean soldOut) {

    public RefundItem {
        if (unitPrice < 0) {
            throw new IllegalArgumentException("단가는 0 이상이어야 합니다: " + unitPrice);
        }
        if (quantity < 1) {
            throw new IllegalArgumentException("수량은 1 이상이어야 합니다: " + quantity);
        }
    }

    /** 단가 × 수량. */
    public int amount() {
        return Math.multiplyExact(unitPrice, quantity);
    }
}
