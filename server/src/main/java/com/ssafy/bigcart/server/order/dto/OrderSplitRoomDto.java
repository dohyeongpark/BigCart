package com.ssafy.bigcart.server.order.dto;

import java.time.LocalDateTime;

/**
 * 고객 주문에 붙는 소분 방 정보.
 *
 * @param status         OPEN / FULL / CANCELED
 * @param collectedCount 지금까지 모인 낱개 수. 취소되지 않은 주문의 모든 상품 수량 합
 * @param totalCount     다 모여야 하는 낱개 수. 방이 나누는 모든 상품의 합
 * @param closesAt       모집 마감 시각
 */
public record OrderSplitRoomDto(
        long roomId,
        String title,
        String status,
        int collectedCount,
        int totalCount,
        LocalDateTime closesAt) {
}
