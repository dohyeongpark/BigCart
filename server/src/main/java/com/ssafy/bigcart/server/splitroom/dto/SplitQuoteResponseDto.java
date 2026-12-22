package com.ssafy.bigcart.server.splitroom.dto;

import java.util.List;

/**
 * 수량별 금액. 금액 이름과 뜻은 일반 주문 견적(QuoteResponseDto)과 같다.
 *
 * @param items                     고른 상품별 금액. 방의 상품 순서
 * @param deliveryAvailable         배송지 좌표가 없으면 판정하지 않고 true
 * @param deliveryUnavailableReason 배송 불가 사유. 가능하면 null
 */
public record SplitQuoteResponseDto(
        List<SplitQuoteItemDto> items,
        int itemsAmount,
        int serviceFee,
        int deliveryFee,
        int totalAmount,
        boolean deliveryAvailable,
        String deliveryUnavailableReason) {
}
