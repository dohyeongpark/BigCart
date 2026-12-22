package com.ssafy.bigcart.server.shopper.dto;

public record ShopperSplitRoomProductRowDto(long splitRoomId, long productId, String productName,
                                            int bundlePrice, int bundleCount) {
}
