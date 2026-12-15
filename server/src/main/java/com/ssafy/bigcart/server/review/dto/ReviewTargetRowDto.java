package com.ssafy.bigcart.server.review.dto;

import com.ssafy.bigcart.server.order.domain.OrderItemStatus;
import com.ssafy.bigcart.server.order.domain.OrderStatus;

/** 후기를 쓰려는 주문 품목 한 행(order_item + orders.status). */
public record ReviewTargetRowDto(
        long productId,
        OrderStatus orderStatus,
        OrderItemStatus itemStatus) {

    /** 받은 품목인지: 주문이 수령 완료(COMPLETED)이고 품목을 담았을(PICKED) 때만. 품절 품목은 받지 않았다. */
    public boolean isReceived() {
        return orderStatus == OrderStatus.COMPLETED && itemStatus == OrderItemStatus.PICKED;
    }
}
