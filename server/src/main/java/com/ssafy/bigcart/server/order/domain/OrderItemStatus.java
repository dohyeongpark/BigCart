package com.ssafy.bigcart.server.order.domain;

/**
 * 주문 품목 상태. 값 이름은 order_item.status 의 CHECK 제약과 같다.
 * PENDING(대기) → PICKED(담음) 또는 SOLD_OUT(품절).
 */
public enum OrderItemStatus {
    PENDING,
    PICKED,
    SOLD_OUT;

    /**
     * 대기 상태의 품목만 담음·품절로 바꿀 수 있다.
     * 한 번 처리한 품목은 되돌리지 않는다(담음↔품절, 대기로 복귀 모두 불가). 2026-12-14 확정.
     */
    public boolean canTransitionTo(OrderItemStatus next) {
        return this == PENDING && (next == PICKED || next == SOLD_OUT);
    }

    /** 쇼퍼가 처리를 마친 품목인지(담음 또는 품절). */
    public boolean isProcessed() {
        return this != PENDING;
    }
}
