package com.ssafy.bigcart.server.order.dto;

/**
 * 배송 시간대 한 칸.
 *
 * @param id        주문할 때 slotId 로 보내는 값. 예: 14-16
 * @param startTime "HH:mm"
 * @param endTime   "HH:mm"
 * @param closed    마감돼 고를 수 없으면 true
 */
public record DeliverySlotDto(String id, String startTime, String endTime, boolean closed) {
}
