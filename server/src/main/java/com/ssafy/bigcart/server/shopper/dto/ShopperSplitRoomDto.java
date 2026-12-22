package com.ssafy.bigcart.server.shopper.dto;

import java.util.List;

/**
 * 소분 주문이 속한 방. 쇼퍼는 묶음 하나를 사서 orders 의 수량대로 나누고 그 순서대로 배달한다.
 *
 * @param productName 규격까지 들어간 상품 이름
 * @param status      방 전체의 주문 상태. 모든 배송지를 마쳐야 COMPLETED 다. 모집 상태(OPEN·FULL)가 아니다
 * @param bundlePrice 방을 만든 때의 묶음 가격
 * @param bundleCount 묶음에 든 낱개 수
 * @param orders      방의 주문 전부(매장에서 가까운 순). 방에서 나간 사람의 주문은 없다
 */
public record ShopperSplitRoomDto(
        long roomId,
        String title,
        String productName,
        String status,
        int bundlePrice,
        int bundleCount,
        List<ShopperSplitRoomOrderDto> orders) {
}
