package com.ssafy.bigcart.server.notification.fcm;

import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 서비스 계정 키 경로가 있으면 실제 FCM 으로, 없으면 로그만 남기는 발송기를 쓴다. */
@Configuration
public class FcmConfig {

    private static final Logger log = LoggerFactory.getLogger(FcmConfig.class);

    @Bean
    FcmSender fcmSender(@Value("${bigcart.fcm.credentials-path:}") String credentialsPath) {
        if (credentialsPath.isBlank()) {
            log.warn("bigcart.fcm.credentials-path 가 비어 있어 FCM 을 보내지 않습니다(알림함 저장은 합니다).");
            return new LogOnlyFcmSender();
        }
        return new HttpV1FcmSender(Path.of(credentialsPath));
    }
}
