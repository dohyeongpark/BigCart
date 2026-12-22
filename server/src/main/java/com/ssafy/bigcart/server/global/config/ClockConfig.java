package com.ssafy.bigcart.server.global.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 배송 마감처럼 현재 시각에 따라 달라지는 규칙이 쓰는 시계. 통합 테스트는 TestClockConfig 로 바꿔 끼운다. */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Seoul"));
    }
}
