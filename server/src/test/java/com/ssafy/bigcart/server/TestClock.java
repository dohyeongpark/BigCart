package com.ssafy.bigcart.server;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** 테스트가 시각을 정하는 시계. set 을 부르기 전에는 실제 시각을 준다. */
public class TestClock extends Clock {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private volatile Instant fixed;

    /** 한국 시각으로 멈춘다. */
    public void set(LocalDateTime now) {
        fixed = now.atZone(SEOUL).toInstant();
    }

    @Override
    public Instant instant() {
        Instant now = fixed;
        return now == null ? Instant.now() : now;
    }

    @Override
    public ZoneId getZone() {
        return SEOUL;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("테스트 시계는 한국 시각만 쓴다");
    }
}
