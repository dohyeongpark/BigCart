package com.ssafy.bigcart.server.order.domain;

import java.util.Collection;

/**
 * 주문·품목 상태 전이 규칙. DB·HTTP 없이 상태 값만으로 판단한다.
 * 동작 메서드는 다음 상태를 돌려주고, 허용되지 않으면 IllegalStateException 을 던진다.
 * 서비스 계층에서 IllegalStateException 을 BusinessException 으로 바꾼다:
 * 고객 취소 거부는 ORDER_NOT_CANCELABLE, 그 밖의 전이 거부는 INVALID_STATUS.
 * 쇼퍼 재배정·관리자 강제 취소는 이번 범위에 넣지 않는다.
 */
public final class OrderStateMachine {

    private OrderStateMachine() {
    }

    /** 쇼퍼 수락: PLACED → ASSIGNED (S01). 동시 수락은 DB 조건부 업데이트로 막는다. */
    public static OrderStatus accept(OrderStatus current) {
        return move(current, OrderStatus.PLACED, OrderStatus.ASSIGNED);
    }

    /** 장보기 시작: ASSIGNED → SHOPPING (S02). 매장 반경 검증은 호출하는 쪽에서 한다. */
    public static OrderStatus startShopping(OrderStatus current) {
        return move(current, OrderStatus.ASSIGNED, OrderStatus.SHOPPING);
    }

    /** 결제 완료: SHOPPING → PAID (S04). 모든 품목이 처리됐고 전부 품절은 아니어야 한다. */
    public static OrderStatus pay(OrderStatus current, Collection<OrderItemStatus> items) {
        if (!canPay(current, items)) {
            throw new IllegalStateException("결제 완료로 바꿀 수 없어요: 상태=" + current + ", 품목=" + items);
        }
        return OrderStatus.PAID;
    }

    /** 배송 출발: PAID → DELIVERING. */
    public static OrderStatus depart(OrderStatus current) {
        return move(current, OrderStatus.PAID, OrderStatus.DELIVERING);
    }

    /** 수령 완료: DELIVERING → COMPLETED (문 앞 완료 또는 NFC 태그). */
    public static OrderStatus complete(OrderStatus current) {
        return move(current, OrderStatus.DELIVERING, OrderStatus.COMPLETED);
    }

    /** 고객 취소: PLACED → CANCELED (O04). 그 외 상태는 거부한다. */
    public static OrderStatus cancelByCustomer(OrderStatus current) {
        if (current == null || !current.isCustomerCancelable()) {
            throw new IllegalStateException("접수 상태에서만 고객이 취소할 수 있어요: 상태=" + current);
        }
        return OrderStatus.CANCELED;
    }

    /** 전 품목 품절 자동 취소: SHOPPING → CANCELED (O03). 모든 품목이 품절이어야 한다. */
    public static OrderStatus autoCancelAllSoldOut(OrderStatus current, Collection<OrderItemStatus> items) {
        if (current != OrderStatus.SHOPPING || !isAllSoldOut(items)) {
            throw new IllegalStateException("전 품목 품절 자동 취소 조건이 아니에요: 상태=" + current + ", 품목=" + items);
        }
        return OrderStatus.CANCELED;
    }

    /** 품목 담음·품절 처리 (S03). 주문이 장보기 중이고 품목이 대기 상태여야 한다. */
    public static OrderItemStatus processItem(OrderStatus orderStatus, OrderItemStatus current, OrderItemStatus next) {
        if (orderStatus == null || !orderStatus.canProcessItems()) {
            throw new IllegalStateException("장보기 중에만 품목을 처리할 수 있어요: 주문 상태=" + orderStatus);
        }
        if (current == null || !current.canTransitionTo(next)) {
            throw new IllegalStateException("품목 상태를 바꿀 수 없어요: " + current + " → " + next);
        }
        return next;
    }

    /** 결제 단계로 갈 수 있는지: 장보기 중 + 모든 품목 처리 완료 + 전부 품절은 아님. */
    public static boolean canPay(OrderStatus current, Collection<OrderItemStatus> items) {
        return current == OrderStatus.SHOPPING && isAllProcessed(items) && !isAllSoldOut(items);
    }

    /** 모든 품목이 담음 또는 품절로 처리됐는지. 품목이 없으면 false. */
    public static boolean isAllProcessed(Collection<OrderItemStatus> items) {
        return items != null && !items.isEmpty() && items.stream().allMatch(s -> s != null && s.isProcessed());
    }

    /** 모든 품목이 품절인지. 품목이 없으면 false. */
    public static boolean isAllSoldOut(Collection<OrderItemStatus> items) {
        return items != null && !items.isEmpty() && items.stream().allMatch(s -> s == OrderItemStatus.SOLD_OUT);
    }

    private static OrderStatus move(OrderStatus current, OrderStatus expected, OrderStatus next) {
        if (current != expected) {
            throw new IllegalStateException("허용되지 않는 상태 전이예요: " + current + " → " + next);
        }
        return next;
    }
}
