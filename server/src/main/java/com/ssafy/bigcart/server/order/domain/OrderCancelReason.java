package com.ssafy.bigcart.server.order.domain;

/** 주문 취소 사유. 값 이름은 orders.cancel_reason 의 CHECK 제약과 같다. */
public enum OrderCancelReason {
    /** 접수 상태에서 고객이 취소 */
    CUSTOMER,
    /** 장보기 중 모든 품목이 품절돼 자동 취소 */
    ALL_SOLD_OUT,
    /** 소분 방에서 나감 */
    ROOM_LEFT,
    /** 방장이 소분 방을 지움 */
    ROOM_DELETED,
    /** 마감까지 소분 방의 수량이 다 모이지 않아 자동 취소 */
    ROOM_NOT_FILLED,
    /** 다 찬 소분 방을 배송일 낮 12시까지 아무도 수락하지 않아 자동 취소 */
    NO_SHOPPER
}
