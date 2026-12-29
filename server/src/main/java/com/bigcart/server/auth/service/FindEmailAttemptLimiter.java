package com.bigcart.server.auth.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 아이디 찾기를 되풀이해 이름·휴대폰 번호 쌍이 가입돼 있는지와 가린 이메일을 알아내는 것을 막는다.
 * 접속 주소(IP)마다 10분 창을 두고 그 안에서 5번까지만 찾는다. 찾았든 못 찾았든 한 번으로 세고, 찾아도 횟수를 지우지 않는다
 * (지우면 아는 회원 하나를 사이에 끼워 넣어 계속 물어볼 수 있다).
 * 방식은 로그인 시도 제한(LoginAttemptLimiter)과 같다: 서버가 한 대뿐이라 메모리에 두고, 끝난 창은 다음 시도 때 지운다.
 */
@Component
public class FindEmailAttemptLimiter {

    static final Duration WINDOW = Duration.ofMinutes(10);
    static final int MAX_ATTEMPTS = 5;

    private record Attempts(Instant windowEndsAt, int count) {
    }

    private final Map<String, Attempts> attempts = new HashMap<>();
    private final Clock clock;

    public FindEmailAttemptLimiter() {
        this(Clock.systemUTC());
    }

    FindEmailAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 회원을 찾기 전에 부른다. 시도를 하나 세고, 이 주소가 창 안에서 이미 5번 찾았으면 TOO_MANY_REQUESTS 다. */
    public synchronized void acquire(String clientIp) {
        Instant now = clock.instant();
        attempts.values().removeIf(old -> !now.isBefore(old.windowEndsAt()));
        Attempts current = attempts.get(clientIp);
        if (current == null) {
            attempts.put(clientIp, new Attempts(now.plus(WINDOW), 1));
            return;
        }
        if (current.count() >= MAX_ATTEMPTS) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "아이디 찾기를 여러 번 시도했어요. 10분 뒤에 다시 시도해 주세요.");
        }
        attempts.put(clientIp, new Attempts(current.windowEndsAt(), current.count() + 1));
    }
}
