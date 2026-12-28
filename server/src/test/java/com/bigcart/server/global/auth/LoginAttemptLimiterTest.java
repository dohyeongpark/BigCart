package com.bigcart.server.global.auth;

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

class LoginAttemptLimiterTest {

    static final Instant NOW = Instant.parse("2026-12-28T00:00:00Z");
    static final long MEMBER = 2;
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
    LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);

    @Test
    void 같은_회원에_같은_주소로_5번까지_시도하고_6번째는_TOO_MANY_REQUESTS_다() {
        시도한다(MEMBER, HOME_IP, 5);

        assertThatThrownBy(() -> limiter.acquire(MEMBER, HOME_IP))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS)
                .hasMessage("로그인을 여러 번 틀렸어요. 10분 뒤에 다시 시도해 주세요.");
    }

    @Test
    void 첫_시도에서_10분이_지나면_다시_5번_시도할_수_있다() {
        시도한다(MEMBER, HOME_IP, 1);
        clock.now = NOW.plus(Duration.ofMinutes(9));
        시도한다(MEMBER, HOME_IP, 4);
        막혀_있다(MEMBER, HOME_IP);

        // 창은 마지막 시도가 아니라 첫 시도에서 10분이다. 막힌 뒤에 계속 눌러도 늘어나지 않는다
        clock.now = NOW.plus(Duration.ofMinutes(10)).minusSeconds(1);
        막혀_있다(MEMBER, HOME_IP);

        clock.now = NOW.plus(Duration.ofMinutes(10));
        시도한다(MEMBER, HOME_IP, 5);
        막혀_있다(MEMBER, HOME_IP);
    }

    @Test
    void 로그인에_성공하면_횟수를_지워서_다시_5번_시도할_수_있다() {
        시도한다(MEMBER, HOME_IP, 4);

        limiter.reset(MEMBER, HOME_IP);

        시도한다(MEMBER, HOME_IP, 5);
        막혀_있다(MEMBER, HOME_IP);
    }

    @Test
    void 접속_주소가_다르면_따로_세서_남이_틀려도_회원이_막히지_않는다() {
        시도한다(MEMBER, OTHER_IP, 5);
        막혀_있다(MEMBER, OTHER_IP);

        시도한다(MEMBER, HOME_IP, 5);
    }

    @Test
    void 회원이_다르면_같은_주소에서도_따로_센다() {
        시도한다(MEMBER, HOME_IP, 5);
        막혀_있다(MEMBER, HOME_IP);

        시도한다(MEMBER + 1, HOME_IP, 5);
    }

    @Test
    void 성공해서_지우는_것은_그_주소의_횟수뿐이다() {
        시도한다(MEMBER, OTHER_IP, 5);

        limiter.reset(MEMBER, HOME_IP);

        막혀_있다(MEMBER, OTHER_IP);
    }

    private void 시도한다(long memberId, String clientIp, int times) {
        for (int i = 0; i < times; i++) {
            assertThatCode(() -> limiter.acquire(memberId, clientIp)).doesNotThrowAnyException();
        }
    }

    private void 막혀_있다(long memberId, String clientIp) {
        assertThatThrownBy(() -> limiter.acquire(memberId, clientIp))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }
}
