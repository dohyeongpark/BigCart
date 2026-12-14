package com.ssafy.bigcart.server.notification.fcm;

import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 서비스 계정 키 경로가 있으면 실제 FCM 으로, 없으면 로그만 남기는 발송기를 쓴다. */
@Configuration
public class FcmConfig {

    public static final String EXECUTOR = "fcmExecutor";

    private static final Logger log = LoggerFactory.getLogger(FcmConfig.class);

    /** FCM 은 응답을 늦추지 않게 이 스레드에서 보낸다. 대기열이 차면 요청 스레드에서 보낸다(알림을 버리지 않음). */
    @Bean(name = EXECUTOR)
    Executor fcmExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("fcm-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    @Bean
    FcmSender fcmSender(@Value("${bigcart.fcm.credentials-path:}") String credentialsPath) {
        if (credentialsPath.isBlank()) {
            log.warn("bigcart.fcm.credentials-path 가 비어 있어 FCM 을 보내지 않습니다(알림함 저장은 합니다).");
            return new LogOnlyFcmSender();
        }
        return new HttpV1FcmSender(Path.of(credentialsPath));
    }
}
