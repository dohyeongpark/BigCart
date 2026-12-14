package com.ssafy.bigcart.server.notification.dto;

import java.time.LocalDateTime;

/**
 * 알림함 한 줄. 앱 NotificationDto 와 같은 모양이다.
 *
 * @param read 읽음 여부. 테이블에 읽음 컬럼이 없어 항상 false 다. TODO: 읽음 처리가 필요해지면 컬럼과 API 추가
 */
public record NotificationResponseDto(long id, String type, String title, String body, Long orderId,
                                      boolean read, LocalDateTime createdAt) {

    public static NotificationResponseDto from(NotificationDto row) {
        return new NotificationResponseDto(row.getId(), row.getType(), row.getTitle(), row.getBody(),
                row.getOrderId(), false, row.getCreatedAt());
    }
}
