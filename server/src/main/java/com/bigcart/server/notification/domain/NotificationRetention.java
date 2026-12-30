package com.bigcart.server.notification.domain;

import java.time.LocalDateTime;

/** 알림함 보관 기간. 만든 지 이 기간이 넘은 알림은 새벽 정리 작업이 지운다. */
public final class NotificationRetention {

    private NotificationRetention() {
    }

    /**
     * 이 시각보다 먼저 만든 알림이 지울 대상이다. 딱 retentionDays 일 전에 만든 알림은 아직 남긴다.
     *
     * @param retentionDays 1 이상
     */
    public static LocalDateTime deleteBefore(LocalDateTime now, int retentionDays) {
        if (retentionDays < 1) {
            throw new IllegalArgumentException("보관 기간은 1일 이상이어야 합니다: " + retentionDays);
        }
        return now.minusDays(retentionDays);
    }
}
