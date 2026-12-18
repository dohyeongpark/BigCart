package com.ssafy.bigcart.server.order.dto;

/**
 * 주문 상세의 품목. 앱 OrderItemDto 와 같은 모양에 orderItemId·reviewId 를 더 준다
 * (앱은 모르는 필드를 무시한다).
 *
 * @param name        주문 시점 상품명 (order_item.product_name)
 * @param price       주문 시점 단가 (order_item.unit_price)
 * @param status      PENDING / PICKED / SOLD_OUT
 * @param orderItemId 후기를 쓸 때 보내는 주문 품목 id (order_item.id)
 * @param reviewId    이 품목에 쓴 후기 id. 아직 안 썼으면 null (앱은 "후기 쓰기"·"후기 수정" 을 고른다)
 * @param imageUrl    상품 사진 주소 (product.image). 없으면 null
 */
public record OrderItemDto(
        long productId,
        String name,
        int quantity,
        int price,
        String status,
        long orderItemId,
        Long reviewId,
        String imageUrl) {
}
