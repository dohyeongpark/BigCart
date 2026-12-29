package com.bigcart.server.membership.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 남은 회원권 사진을 하루에 한 번 치운다.
 * 회원권 사진은 심사가 끝나면 바로 지우지만, 저장 도중 서버가 꺼졌거나 삭제가 실패하면 파일이 남는다.
 */
@Component
public class MembershipPhotoCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(MembershipPhotoCleanupScheduler.class);

    private final MembershipService membershipService;

    public MembershipPhotoCleanupScheduler(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void cleanUp() {
        try {
            int deleted = membershipService.cleanUpPhotos();
            if (deleted > 0) {
                log.info("심사 대기 건이 가리키지 않는 회원권 사진 {}개를 지웠습니다", deleted);
            }
        } catch (RuntimeException e) {
            log.error("회원권 사진을 정리하지 못했습니다. 내일 다시 시도합니다", e);
        }
    }
}
