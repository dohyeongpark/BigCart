package com.ssafy.bigcart.server.order.dto;

import java.time.LocalDateTime;

/**
 * 내 주문 목록 한 줄. 앱 OrderSummaryDto 와 같은 모양이다.
 *
 * @param totalAmount 지금 기준 결제 금액 = 승인 금액 − 환불액 (취소면 0)
 * @param refundAmount 환불액 (환불이 없으면 0, 취소면 승인 금액 전액)
 */
public record OrderSummaryDto(
        long id,
        String storeName,
        String status,
        int totalAmount,
        LocalDateTime createdAt,
        int itemCount,
        int refundAmount) {
}
