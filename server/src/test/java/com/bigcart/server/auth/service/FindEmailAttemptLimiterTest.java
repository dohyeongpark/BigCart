package com.bigcart.server.auth.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class FindEmailAttemptLimiterTest {

    static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");
    static final String HOME_IP = "203.0.113.7";
    static final String OTHER_IP = "198.51.100.9";

    /** 테스트 안에서 시간을 앞으로 돌리는 시계. */
    static class MovableClock extends Clock {
        Instant now = NOW;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    MovableClock clock = new MovableClock();
    FindEmailAttemptLimiter limiter = new FindEmailAttemptLimiter(clock);

    @Test
    void 같은_주소에서_5번까지_찾고_6번째는_TOO_MANY_REQUESTS_다() {
        찾는다(HOME_IP, FindEmailAttemptLimiter.MAX_ATTEMPTS);

        assertThatThrownBy(() -> limiter.acquire(HOME_IP))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS)
                .hasMessage("아이디 찾기를 여러 번 시도했어요. 10분 뒤에 다시 시도해 주세요.");
    }

    @Test
    void 주소가_다르면_따로_센다() {
        찾는다(HOME_IP, FindEmailAttemptLimiter.MAX_ATTEMPTS);
        막혀_있다(HOME_IP);

        찾는다(OTHER_IP, FindEmailAttemptLimiter.MAX_ATTEMPTS);
        막혀_있다(OTHER_IP);
    }

    @Test
    void 첫_시도에서_10분이_지나면_다시_5번_찾을_수_있다() {
        찾는다(HOME_IP, 1);
        clock.now = NOW.plus(Duration.ofMinutes(9));
        찾는다(HOME_IP, 4);
        막혀_있다(HOME_IP);

        // 창은 마지막 시도가 아니라 첫 시도에서 10분이다. 막힌 뒤에 계속 눌러도 늘어나지 않는다
        clock.now = NOW.plus(FindEmailAttemptLimiter.WINDOW).minusSeconds(1);
        막혀_있다(HOME_IP);

        clock.now = NOW.plus(FindEmailAttemptLimiter.WINDOW);
        찾는다(HOME_IP, FindEmailAttemptLimiter.MAX_ATTEMPTS);
        막혀_있다(HOME_IP);
    }

    private void 찾는다(String clientIp, int times) {
        for (int i = 0; i < times; i++) {
            assertThatCode(() -> limiter.acquire(clientIp)).doesNotThrowAnyException();
        }
    }

    private void 막혀_있다(String clientIp) {
        assertThatThrownBy(() -> limiter.acquire(clientIp))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }
}
