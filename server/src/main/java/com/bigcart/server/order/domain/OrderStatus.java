package com.bigcart.server.order.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * 주문 상태. 값 이름은 orders.status 의 CHECK 제약과 같다.
 * PLACED(접수) → ASSIGNED(배정) → SHOPPING(장보기) → PAID(결제) → DELIVERING(배송) → COMPLETED(수령), 또는 CANCELED(취소).
 */
public enum OrderStatus {
    PLACED,
    ASSIGNED,
    SHOPPING,
    PAID,
    DELIVERING,
    COMPLETED,
    CANCELED;

    /**
     * 상태 표만 보고 from → to 전이가 허용되는지 본다.
     * PLACED → CANCELED 는 고객 취소, SHOPPING → CANCELED 는 전 품목 품절 자동 취소만 해당하므로
     * 실제 전이는 조건까지 확인하는 {@link OrderStateMachine} 의 동작 메서드를 쓴다.
     */
    public boolean canTransitionTo(OrderStatus next) {
        return next != null && allowedNext().contains(next);
    }

    /** 이 상태에서 갈 수 있는 다음 상태 목록. 수령·취소는 끝 상태라 비어 있다. */
    public Set<OrderStatus> allowedNext() {
        return switch (this) {
            case PLACED -> EnumSet.of(ASSIGNED, CANCELED);
            case ASSIGNED -> EnumSet.of(SHOPPING);
            case SHOPPING -> EnumSet.of(PAID, CANCELED);
            case PAID -> EnumSet.of(DELIVERING);
            case DELIVERING -> EnumSet.of(COMPLETED);
            case COMPLETED, CANCELED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    /** 더 이상 바뀌지 않는 끝 상태인지. */
    public boolean isTerminal() {
        return this == COMPLETED || this == CANCELED;
    }

    /** 고객이 취소할 수 있는 상태인지. 쇼퍼 배정 전(접수)에서만 된다(O04). */
    public boolean isCustomerCancelable() {
        return this == PLACED;
    }

    /**
     * 쇼퍼가 주문을 맡아 일하는 중인지(배정부터 배송 중까지). 고객에게는 이 동안에만 쇼퍼 전화번호를 주고,
     * 쇼퍼에게도 이 동안에만 고객 전화번호·요청 사항·전체 주소를 준다.
     */
    public boolean isShopperWorking() {
        return this == ASSIGNED || this == SHOPPING || this == PAID || this == DELIVERING;
    }

    /** 쇼퍼가 품목을 담음·품절 처리할 수 있는 상태인지. 장보기 중에만 된다(S03). */
    public boolean canProcessItems() {
        return this == SHOPPING;
    }
}
