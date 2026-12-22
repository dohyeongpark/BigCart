package com.ssafy.bigcart.server.shopper.dto;

/**
 * 소분 방의 주문 한 건이자 배송지 한 곳.
 *
 * @param customerName       고객 표시 이름. 닉네임, 없으면 가린 실명("김○○")
 * @param quantity           이 사람이 받을 낱개 수
 * @param address            배송지 주소. 수락 전에는 주소 앞 두 단어만 준다
 * @param distanceFromStoreM 매장에서 배송지까지 직선거리(m). 수락 전에는 null
 * @param status             주문 상태. 배달을 마친 곳은 COMPLETED
 */
public record ShopperSplitRoomOrderDto(
        long orderId,
        String customerName,
        int quantity,
        String address,
        Integer distanceFromStoreM,
        String status) {
}
