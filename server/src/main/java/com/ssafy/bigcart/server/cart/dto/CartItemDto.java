package com.ssafy.bigcart.server.cart.dto;

/**
 * 장바구니에 담긴 상품 한 개. 상품 목록의 상품 한 개(ProductListItemDto)와 같은 모양에 수량을 더 준다.
 *
 * @param price    지금 상품 가격 (product.price). 담을 때의 가격은 저장하지 않는다
 * @param quantity 담은 수량, 1~999
 */
public record CartItemDto(
        long id,
        String name,
        String category,
        int price,
        String imageUrl,
        String unit,
        int orderCount,
        int quantity) {
}
