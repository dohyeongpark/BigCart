package com.ssafy.bigcart.server.order.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 내 주문 목록 한 줄. 앱 OrderSummaryDto 와 같은 모양에 refundAmount 부터 더 준다(앱은 모르는 필드를 무시한다).
 *
 * @param totalAmount 지금 기준 결제 금액 = 승인 금액 − 환불액 (취소면 0)
 * @param refundAmount 환불액 (환불이 없으면 0, 취소면 승인 금액 전액)
 * @param deliveryDate 배송 날짜. 날짜 없이 주문했으면 null
 * @param slotId       배송 시간대. 예: 14-16. 소분 주문이거나 날짜 없이 주문했으면 null
 * @param splitRoom    소분 주문이면 그 방, 일반 주문은 null
 */
public record OrderSummaryDto(
        long id,
        String storeName,
        String status,
        int totalAmount,
        LocalDateTime createdAt,
        int itemCount,
        int refundAmount,
        LocalDate deliveryDate,
        String slotId,
        OrderSplitRoomDto splitRoom) {
}
