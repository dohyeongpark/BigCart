package com.bigcart.server.review.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SummaryCircuitBreakerTest {

    static final Instant T0 = Instant.parse("2026-12-30T03:00:00Z");
    static final Duration PAUSE = Duration.ofMinutes(30);

    @Test
    void 연달아_세_번_실패하면_30분_동안_멈춘다() {
        SummaryCircuitBreaker breaker = new SummaryCircuitBreaker(3, PAUSE);
        assertThat(breaker.recordFailure(T0)).isFalse();
        assertThat(breaker.recordFailure(T0)).isFalse();
        assertThat(breaker.isOpen(T0)).isFalse();

        assertThat(breaker.recordFailure(T0)).isTrue();
        assertThat(breaker.isOpen(T0)).isTrue();
        assertThat(breaker.isOpen(T0.plus(PAUSE).minusSeconds(1))).isTrue();
        assertThat(breaker.isOpen(T0.plus(PAUSE))).isFalse();
    }

    @Test
    void 중간에_한_번_성공하면_처음부터_다시_센다() {
        SummaryCircuitBreaker breaker = new SummaryCircuitBreaker(3, PAUSE);
        breaker.recordFailure(T0);
        breaker.recordFailure(T0);
        breaker.recordSuccess();
        assertThat(breaker.recordFailure(T0)).isFalse();
        assertThat(breaker.isOpen(T0)).isFalse();
    }

    @Test
    void 멈춘_시간이_지난_뒤_또_실패하면_곧바로_다시_멈춘다() {
        SummaryCircuitBreaker breaker = new SummaryCircuitBreaker(3, PAUSE);
        breaker.recordFailure(T0);
        breaker.recordFailure(T0);
        breaker.recordFailure(T0);
        Instant later = T0.plus(PAUSE);
        assertThat(breaker.isOpen(later)).isFalse();

        assertThat(breaker.recordFailure(later)).isTrue();
        assertThat(breaker.isOpen(later.plusSeconds(1))).isTrue();
    }

    @Test
    void 멈춘_뒤에_성공하면_풀린다() {
        SummaryCircuitBreaker breaker = new SummaryCircuitBreaker(1, PAUSE);
        breaker.recordFailure(T0);
        breaker.recordSuccess();
        assertThat(breaker.isOpen(T0)).isFalse();
    }

    @Test
    void 기준이_0_이하면_차단기를_쓰지_않는다() {
        SummaryCircuitBreaker breaker = new SummaryCircuitBreaker(0, PAUSE);
        for (int i = 0; i < 100; i++) {
            assertThat(breaker.recordFailure(T0)).isFalse();
        }
        assertThat(breaker.isOpen(T0)).isFalse();
    }
}
