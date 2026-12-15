package com.ssafy.bigcart.server.order.dto;

/**
 * 견적 응답. 앱 QuoteResponse 와 같은 모양이다.
 *
 * @param itemsAmount               상품 금액
 * @param serviceFee                대행 수수료
 * @param deliveryFee               배송비 (할증 반영)
 * @param totalAmount               결제 예정 금액
 * @param deliveryAvailable         배송지가 매장 배송 반경 안이면 true. 배송지 좌표가 없으면 판정하지 않고 true
 * @param deliveryUnavailableReason 배송 불가 사유. 가능하면 null
 * @param grade                     수수료 할인에 쓴 고객 Stamp 등급(WELCOME·SILVER·GOLD·VIP)
 * @param feeDiscountPercent        대행 수수료 할인율(%). serviceFee 에 이미 반영돼 있다.
 */
public record QuoteResponseDto(
        int itemsAmount,
        int serviceFee,
        int deliveryFee,
        int totalAmount,
        boolean deliveryAvailable,
        String deliveryUnavailableReason,
        String grade,
        int feeDiscountPercent) {
}
