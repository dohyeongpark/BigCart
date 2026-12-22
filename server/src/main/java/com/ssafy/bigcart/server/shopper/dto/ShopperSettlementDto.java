package com.ssafy.bigcart.server.shopper.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 쇼퍼 배달비 정산. 앱 core/network/dto/ShopperDto.kt 의 ShopperSettlementDto 와 같은 모양이다.
 *
 * @param amountPerDelivery 배달 한 건에 정산하는 금액
 * @param deliveryCount     완료한 배달 수. 소분 구매는 배송지 한 곳이 한 건이다.
 * @param totalAmount       정산 합계
 * @param deliveries        최근에 완료한 배달부터
 */
public record ShopperSettlementDto(
        int amountPerDelivery,
        int deliveryCount,
        int totalAmount,
        List<Item> deliveries) {

    /**
     * @param destination    배송지 주소 앞 두 단어(예: "대구광역시 북구")
     * @param splitRoomTitle 소분 방 제목. 일반 주문은 null
     */
    public record Item(
            long orderId,
            int amount,
            LocalDateTime completedAt,
            String destination,
            String splitRoomTitle) {
    }
}
