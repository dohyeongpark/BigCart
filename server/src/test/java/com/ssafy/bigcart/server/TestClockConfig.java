package com.ssafy.bigcart.server;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 서버가 쓰는 Clock 을 TestClock 으로 바꾼다. 마감과 배송일을 확인하는 통합 테스트가 @Import 한다. */
@TestConfiguration(proxyBeanMethods = false)
public class TestClockConfig {

    @Bean
    @Primary
    TestClock testClock() {
        return new TestClock();
    }
}
