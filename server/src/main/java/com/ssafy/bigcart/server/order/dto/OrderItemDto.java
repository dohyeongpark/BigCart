package com.ssafy.bigcart.server.order.dto;

/**
 * 주문 상세의 품목. 앱 OrderItemDto 와 같은 모양이다.
 *
 * @param name  주문 시점 상품명 (order_item.product_name)
 * @param price 주문 시점 단가 (order_item.unit_price)
 * @param status PENDING / PICKED / SOLD_OUT
 */
public record OrderItemDto(
        long productId,
        String name,
        int quantity,
        int price,
        String status) {
}
