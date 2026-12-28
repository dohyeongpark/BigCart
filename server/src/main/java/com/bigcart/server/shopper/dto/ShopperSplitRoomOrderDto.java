package com.bigcart.server.shopper.dto;

import java.util.List;

/**
 * 소분 방의 주문 한 건이자 배송지 한 곳.
 *
 * @param customerName       고객 표시 이름. 닉네임, 없으면 가린 실명("김○○")
 * @param items              이 사람에게 나눠 줄 상품. 품절된 상품은 빠진다
 * @param address            배송지 주소. 수락 전과 이 주문의 배달 완료·취소 뒤에는 동(도로명 주소는 길 이름)까지만 준다
 * @param distanceFromStoreM 매장에서 배송지까지 직선거리(m). 주소를 동까지만 줄 때는 null 이다(방의 주문 순서는 그대로 가까운 순)
 * @param status             주문 상태. 배달을 마친 곳은 COMPLETED
 */
public record ShopperSplitRoomOrderDto(
        long orderId,
        String customerName,
        List<ShopperSplitRoomItemDto> items,
        String address,
        Integer distanceFromStoreM,
        String status) {
}
