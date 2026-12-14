package com.ssafy.bigcart.server.review.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 후기 요약을 상품 상세 응답과 따로 만들기 위한 비동기 설정. */
@Configuration
@EnableAsync
public class ReviewSummaryAsyncConfig {

    public static final String EXECUTOR = "reviewSummaryExecutor";

    /** 요약 생성 전용 스레드. 대기열이 차면 이번 생성은 건너뛴다(다음 상세 조회 때 다시 시도). */
    @Bean(name = EXECUTOR)
    public Executor reviewSummaryExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("review-summary-");
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());
        executor.initialize();
        return executor;
    }
}
