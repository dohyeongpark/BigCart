package com.ssafy.bigcart.server.order.domain;

/** 주문 취소 사유. 값 이름은 orders.cancel_reason 의 CHECK 제약과 같다. */
public enum OrderCancelReason {
    /** 접수 상태에서 고객이 취소 */
    CUSTOMER,
    /** 장보기 중 모든 품목이 품절돼 자동 취소 */
    ALL_SOLD_OUT
}
