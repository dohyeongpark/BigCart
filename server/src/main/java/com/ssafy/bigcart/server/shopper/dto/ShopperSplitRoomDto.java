package com.ssafy.bigcart.server.shopper.dto;

import java.util.List;

/**
 * 소분 주문이 속한 방. 쇼퍼는 상품마다 묶음 하나를 사서 orders 의 수량대로 나누고 그 순서대로 배달한다.
 *
 * @param status   방 전체의 주문 상태. 모든 배송지를 마쳐야 COMPLETED 다. 모집 상태(OPEN·FULL)가 아니다
 * @param products 방이 나누는 상품. 방장이 고른 순서
 * @param orders   방의 주문(매장에서 가까운 순). 방에서 나간 사람의 주문은 없다.
 *                 품절로 취소된 주문은 방의 주문이 모두 취소됐을 때만 있다
 */
public record ShopperSplitRoomDto(
        long roomId,
        String title,
        String status,
        List<ShopperSplitRoomProductDto> products,
        List<ShopperSplitRoomOrderDto> orders) {
}
