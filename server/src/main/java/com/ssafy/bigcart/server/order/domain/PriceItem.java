package com.ssafy.bigcart.server.order.domain;

/**
 * 금액 계산용 품목 한 줄. 단가는 주문 시점 product.price 를 복사한 값이다.
 *
 * @param unitPrice 단가 (원, 0 이상)
 * @param quantity  수량 (1 이상)
 */
public record PriceItem(int unitPrice, int quantity) {

    public PriceItem {
        if (unitPrice < 0) {
            throw new IllegalArgumentException("단가는 0 이상이어야 합니다: " + unitPrice);
        }
        if (quantity < 1) {
            throw new IllegalArgumentException("수량은 1 이상이어야 합니다: " + quantity);
        }
    }

    /** 단가 × 수량. int 범위를 넘으면 ArithmeticException. */
    public int amount() {
        return Math.multiplyExact(unitPrice, quantity);
    }
}
