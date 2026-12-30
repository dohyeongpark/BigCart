package com.bigcart.server.notification.fcm;

import com.bigcart.server.member.service.MemberService;
import java.nio.file.Path;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 서비스 계정 키 경로가 있으면 실제 FCM 으로, 없으면 로그만 남기는 발송기를 쓴다. */
@Configuration
public class FcmConfig {

    private static final Logger log = LoggerFactory.getLogger(FcmConfig.class);

    /**
     * 푸시는 응답을 늦추지 않게 이 대기열을 거쳐 따로 보낸다. 서버가 내려갈 때 Spring 이 close() 를 불러 대기 중인 푸시를 보내고 끝낸다.
     * 죽은 토큰은 member 가 "지금도 그 토큰일 때만" 지운다. member 에 기대므로 Spring 은 이 빈을 member·DB 보다 먼저 닫는다.
     */
    @Bean(destroyMethod = "close")
    FcmDispatcher fcmDispatcher(FcmSender sender, MemberService memberService,
                                @Value("${bigcart.fcm.queue-capacity:1000}") int capacity,
                                @Value("${bigcart.fcm.max-queue-wait:PT1M}") Duration maxWait,
                                @Value("${bigcart.fcm.retry-delay:PT10S}") Duration retryDelay,
                                @Value("${bigcart.fcm.shutdown-wait:PT15S}") Duration shutdownWait,
                                @Value("${bigcart.fcm.stats-interval:PT1M}") Duration statsInterval) {
        return new FcmDispatcher(sender, memberService::clearFcmTokenIfSame,
                new FcmQueueSettings(capacity, maxWait, retryDelay, shutdownWait, statsInterval));
    }

    @Bean
    FcmSender fcmSender(@Value("${bigcart.fcm.credentials-path:}") String credentialsPath,
                        @Value("${bigcart.fcm.connect-timeout:PT3S}") Duration connectTimeout,
                        @Value("${bigcart.fcm.read-timeout:PT10S}") Duration readTimeout) {
        if (credentialsPath.isBlank()) {
            log.warn("bigcart.fcm.credentials-path 가 비어 있어 FCM 을 보내지 않습니다(알림함 저장은 합니다).");
            return new LogOnlyFcmSender();
        }
        return new HttpV1FcmSender(Path.of(credentialsPath), connectTimeout, readTimeout);
    }
}
