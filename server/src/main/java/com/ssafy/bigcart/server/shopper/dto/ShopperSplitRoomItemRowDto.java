package com.ssafy.bigcart.server.shopper.dto;

public record ShopperSplitRoomItemRowDto(long orderId, long productId, String productName, int quantity) {
}
