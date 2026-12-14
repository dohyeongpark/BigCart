package com.ssafy.bigcart.server.auth.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PasswordResetStoreTest {

    static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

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

    @Test
    void 인증번호는_3분_재설정_토큰은_10분이_지나면_만료된다() {
        MovableClock clock = new MovableClock();
        PasswordResetStore store = new PasswordResetStore(clock);
        String earlyCode = store.issueCode("early@bigcart.test", 1);
        String lateCode = store.issueCode("late@bigcart.test", 2);

        clock.now = NOW.plusSeconds(179);
        String resetToken = store.verify("early@bigcart.test", earlyCode);

        clock.now = NOW.plusSeconds(180);
        assertThatThrownBy(() -> store.verify("late@bigcart.test", lateCode))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);

        clock.now = NOW.plusSeconds(179 + 600);
        assertThatThrownBy(() -> store.consumeResetToken(resetToken))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);
    }
}
