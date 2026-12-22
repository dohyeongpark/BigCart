package com.ssafy.bigcart.server.shopper.dto;

/**
 * 소분 방이 나누는 상품.
 *
 * @param productName 규격까지 들어간 상품 이름
 * @param bundlePrice 방을 만든 때의 묶음 가격
 * @param bundleCount 묶음에 든 낱개 수
 */
public record ShopperSplitRoomProductDto(long productId, String productName, int bundlePrice, int bundleCount) {
}
