package com.ssafy.bigcart.server.order.dto;

import java.time.LocalDateTime;

/** 주문 상태가 바뀐 시각 한 건 (order_status_history). */
public record OrderStatusHistoryDto(String status, LocalDateTime changedAt) {
}
