package com.ssafy.bigcart.server.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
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

    @Test
    void 인증번호를_다시_받아도_틀린_횟수가_이어져서_합쳐_5번_틀리면_막힌다() {
        PasswordResetStore store = new PasswordResetStore(new MovableClock());
        String email = "guess@bigcart.test";
        store.issueCode(email, 1);
        틀리게_확인한다(store, email, 3);
        String code = store.issueCode(email, 1);
        틀리게_확인한다(store, email, 2);

        // 합쳐 5번 틀렸으니 맞는 인증번호도 받지 않고, 새 인증번호도 10분이 지나기 전에는 주지 않는다
        assertThatThrownBy(() -> store.verify(email, code))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);
        assertThatThrownBy(() -> store.issueCode(email, 1))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 인증번호는_10분에_3번까지_받고_10분이_지나면_다시_받는다() {
        MovableClock clock = new MovableClock();
        PasswordResetStore store = new PasswordResetStore(clock);
        String email = "resend@bigcart.test";
        store.issueCode(email, 1);
        store.issueCode(email, 1);
        store.issueCode(email, 1);
        assertThatThrownBy(() -> store.issueCode(email, 1))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);

        clock.now = NOW.plus(Duration.ofMinutes(10));
        String code = store.issueCode(email, 1);
        assertThat(store.verify(email, code)).isNotBlank();
    }

    /** 6자리 숫자가 아닌 값으로 확인해서 n 번 틀린다. */
    private static void 틀리게_확인한다(PasswordResetStore store, String email, int times) {
        for (int i = 0; i < times; i++) {
            assertThatThrownBy(() -> store.verify(email, "wrong"))
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_VERIFICATION_CODE);
        }
    }
}
