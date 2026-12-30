package com.bigcart.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 정해진 시각 작업(@Scheduled): 새벽 4시 카탈로그 버전 올리기(CatalogServiceImpl), 매분 소분 방 자동 취소(SplitRoomAutoCancelScheduler),
 * 새벽 4시 30분 남은 회원권 사진 치우기(MembershipPhotoCleanupScheduler), 새벽 4시 45분 오래된 알림 지우기(NotificationCleanupScheduler).
 */
@SpringBootApplication
@EnableScheduling
public class ServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServerApplication.class, args);
    }

}
