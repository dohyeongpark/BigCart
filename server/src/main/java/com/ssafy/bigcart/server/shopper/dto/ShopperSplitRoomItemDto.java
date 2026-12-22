package com.ssafy.bigcart.server.shopper.dto;

/**
 * 소분 방의 참여자 한 명에게 나눠 줄 상품.
 *
 * @param quantity 낱개 수
 */
public record ShopperSplitRoomItemDto(long productId, String productName, int quantity) {
}
