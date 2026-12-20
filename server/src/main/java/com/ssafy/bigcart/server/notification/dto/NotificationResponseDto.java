package com.ssafy.bigcart.server.notification.dto;

import java.time.LocalDateTime;

/**
 * 알림함 한 줄. 앱 NotificationDto 와 같은 모양이다.
 *
 * @param read 읽음 여부. read_at 이 있으면 true 다. 앱이 알림함을 열 때 부르는 모두 읽음 API 가 채운다.
 */
public record NotificationResponseDto(long id, String type, String title, String body, Long orderId,
                                      boolean read, LocalDateTime createdAt) {

    public static NotificationResponseDto from(NotificationDto row) {
        return new NotificationResponseDto(row.getId(), row.getType(), row.getTitle(), row.getBody(),
                row.getOrderId(), row.getReadAt() != null, row.getCreatedAt());
    }
}
