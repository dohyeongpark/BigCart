package com.ssafy.bigcart.server.shopper.dto;

/**
 * 쇼퍼 주문 상세의 품목 한 줄.
 *
 * @param price 주문 시점 단가(order_item.unit_price). 품목 금액은 price × quantity
 * @param zone  매장 구역(product.zone: 상온, 냉장, 냉동)
 * @param imageUrl 상품 사진 주소(product.image). 없으면 null
 * @param receiptPrice 기기가 읽은 영수증의 이 품목 줄 금액(단가×수량, 할인 줄 제외). 참고용이고 검증하지 않는다. 없으면 null
 */
public record ShopperOrderItemDto(
        long orderItemId,
        long productId,
        String name,
        int quantity,
        int price,
        String zone,
        String status,
        String imageUrl,
        Integer receiptPrice) {
}
