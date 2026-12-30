package com.bigcart.server.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 보관 기간이 지난 알림을 하루에 한 번 지운다.
 * 한 번에 다 지우면 지우는 동안 잠금과 트랜잭션이 길어지므로 {@link #BATCH_SIZE} 건씩 트랜잭션을 나눠 지운다.
 * 묶음마다 트랜잭션을 따로 열려고 서비스와 나눴다. 같은 클래스 안에서 부르면 트랜잭션이 걸리지 않는다.
 */
@Component
public class NotificationCleanupScheduler {

    static final int BATCH_SIZE = 1000;
    /** 하루에 지우는 묶음 수의 상한(100만 건). 넘는 것은 다음 날 이어서 지운다. 끝나지 않는 반복을 막는다. */
    static final int MAX_BATCHES = 1000;

    private static final Logger log = LoggerFactory.getLogger(NotificationCleanupScheduler.class);

    private final NotificationService notificationService;

    public NotificationCleanupScheduler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Scheduled(cron = "0 45 4 * * *", zone = "Asia/Seoul")
    public void cleanUp() {
        int deleted = 0;
        try {
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                int count = notificationService.deleteExpired(BATCH_SIZE);
                deleted += count;
                if (count < BATCH_SIZE) {
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.error("보관 기간이 지난 알림을 정리하지 못했습니다({}건까지 지움). 내일 이어서 지웁니다", deleted, e);
            return;
        }
        if (deleted > 0) {
            log.info("보관 기간이 지난 알림 {}건을 지웠습니다", deleted);
        }
    }
}
