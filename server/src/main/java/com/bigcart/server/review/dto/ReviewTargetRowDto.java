package com.bigcart.server.review.dto;

import com.bigcart.server.order.domain.OrderItemStatus;
import com.bigcart.server.order.domain.OrderStatus;
import java.time.LocalDateTime;

/**
 * 후기를 쓰려는 주문 품목 한 행(order_item + orders.status).
 *
 * @param completedAt 쓰기 기한을 세는 기준 시각. 주문의 완료 시각이고, 완료 시각이 없는 옛 주문은 주문한 시각이다
 */
public record ReviewTargetRowDto(
        long productId,
        OrderStatus orderStatus,
        OrderItemStatus itemStatus,
        LocalDateTime completedAt) {

    /** 받은 품목인지: 주문이 수령 완료(COMPLETED)이고 품목을 담았을(PICKED) 때만. 품절 품목은 받지 않았다. */
    public boolean isReceived() {
        return orderStatus == OrderStatus.COMPLETED && itemStatus == OrderItemStatus.PICKED;
    }
}
