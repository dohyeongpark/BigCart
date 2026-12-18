package com.ssafy.bigcart.server.shopper.dto;

/**
 * 쇼퍼 주문 상세의 품목 한 줄.
 *
 * @param price 주문 시점 단가(order_item.unit_price). 품목 금액은 price × quantity
 * @param zone  매장 구역(product.zone: 상온, 냉장, 냉동)
 * @param imageUrl 상품 사진 주소(product.image). 없으면 null
 */
public record ShopperOrderItemDto(
        long orderItemId,
        long productId,
        String name,
        int quantity,
        int price,
        String zone,
        String status,
        String imageUrl) {
}
