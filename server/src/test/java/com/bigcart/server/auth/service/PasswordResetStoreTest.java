package com.bigcart.server.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PasswordResetStoreTest {

    static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");
    static final long MEMBER = 1;
    static final long OTHER_MEMBER = 2;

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
        String earlyCode = store.issueCode(MEMBER);
        String lateCode = store.issueCode(OTHER_MEMBER);

        clock.now = NOW.plusSeconds(179);
        String resetToken = store.verify(MEMBER, earlyCode);

        clock.now = NOW.plusSeconds(180);
        assertThatThrownBy(() -> store.verify(OTHER_MEMBER, lateCode))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);

        clock.now = NOW.plusSeconds(179 + 600);
        assertThatThrownBy(() -> store.consumeResetToken(resetToken))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);
    }

    @Test
    void 인증번호를_다시_받아도_틀린_횟수가_이어져서_합쳐_5번_틀리면_막힌다() {
        PasswordResetStore store = new PasswordResetStore(new MovableClock());
        store.issueCode(MEMBER);
        틀리게_확인한다(store, MEMBER, 3);
        String code = store.issueCode(MEMBER);
        틀리게_확인한다(store, MEMBER, 2);

        // 합쳐 5번 틀렸으니 맞는 인증번호도 받지 않고, 새 인증번호도 10분이 지나기 전에는 주지 않는다
        assertThatThrownBy(() -> store.verify(MEMBER, code))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);
        assertThatThrownBy(() -> store.issueCode(MEMBER))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 인증번호는_10분에_3번까지_받고_10분이_지나면_다시_받는다() {
        MovableClock clock = new MovableClock();
        PasswordResetStore store = new PasswordResetStore(clock);
        store.issueCode(MEMBER);
        store.issueCode(MEMBER);
        store.issueCode(MEMBER);
        assertThatThrownBy(() -> store.issueCode(MEMBER))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);

        clock.now = NOW.plus(Duration.ofMinutes(10));
        String code = store.issueCode(MEMBER);
        assertThat(store.verify(MEMBER, code)).isNotBlank();
    }

    @Test
    void 횟수와_인증번호는_회원마다_따로다() {
        PasswordResetStore store = new PasswordResetStore(new MovableClock());
        store.issueCode(MEMBER);
        store.issueCode(MEMBER);
        String code = store.issueCode(MEMBER);

        // 한 회원이 3번을 다 써도 다른 회원은 받을 수 있고, 남의 인증번호로는 확인되지 않는다
        String otherCode = store.issueCode(OTHER_MEMBER);
        String wrongForOther = code.equals(otherCode) ? "wrong" : code;
        assertThatThrownBy(() -> store.verify(OTHER_MEMBER, wrongForOther))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_VERIFICATION_CODE);
        assertThat(store.consumeResetToken(store.verify(OTHER_MEMBER, otherCode))).isEqualTo(OTHER_MEMBER);
    }

    @Test
    void 보내지_못한_인증번호를_취소하면_받은_횟수에서_빠지고_그_인증번호는_쓸_수_없다() {
        PasswordResetStore store = new PasswordResetStore(new MovableClock());

        // 메일 장애로 5번 연달아 못 보내도 3번 제한에 걸리지 않는다
        String canceledCode = null;
        for (int i = 0; i < 5; i++) {
            canceledCode = store.issueCode(MEMBER);
            store.cancelIssue(MEMBER);
        }
        String unsent = canceledCode;
        assertThatThrownBy(() -> store.verify(MEMBER, unsent))
                .as("보내지 못한 인증번호는 버린다")
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VERIFICATION_CODE_EXPIRED);

        // 취소한 것은 세지 않으므로 그 뒤에 3번을 그대로 받는다
        store.issueCode(MEMBER);
        store.issueCode(MEMBER);
        String code = store.issueCode(MEMBER);
        assertThatThrownBy(() -> store.issueCode(MEMBER))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
        assertThat(store.verify(MEMBER, code)).isNotBlank();
    }

    @Test
    void 취소해도_틀린_횟수는_그대로라서_5번_틀린_뒤에는_새_인증번호를_주지_않는다() {
        PasswordResetStore store = new PasswordResetStore(new MovableClock());
        store.issueCode(MEMBER);
        틀리게_확인한다(store, MEMBER, 5);

        store.cancelIssue(MEMBER);

        assertThatThrownBy(() -> store.issueCode(MEMBER))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }

    /** 6자리 숫자가 아닌 값으로 확인해서 n 번 틀린다. */
    private static void 틀리게_확인한다(PasswordResetStore store, long memberId, int times) {
        for (int i = 0; i < times; i++) {
            assertThatThrownBy(() -> store.verify(memberId, "wrong"))
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_VERIFICATION_CODE);
        }
    }
}
