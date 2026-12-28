package com.bigcart.server.global.auth;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 비밀번호를 계속 넣어 보는 것을 막는다. 앱 로그인과 관리자 웹 로그인이 같이 쓴다.
 * 회원과 접속 주소(IP) 한 쌍마다 10분 창을 두고, 그 안에서 5번까지만 비밀번호를 확인한다. 로그인에 성공하면 횟수를 지운다.
 * 회원만으로 세면 남이 일부러 틀려서 그 회원을 잠글 수 있어 접속 주소를 같이 본다.
 * 키는 이메일 글자가 아니라 회원 id 다(DB 는 admin 과 ádmin 을 같은 이메일로 본다).
 * 서버가 한 대뿐이라 메모리에 두고, 끝난 창은 다음 시도 때 지운다.
 */
@Component
public class LoginAttemptLimiter {

    static final Duration WINDOW = Duration.ofMinutes(10);
    static final int MAX_ATTEMPTS = 5;

    private record Key(long memberId, String clientIp) {
    }

    private record Attempts(Instant windowEndsAt, int count) {
    }

    private final Map<Key, Attempts> attempts = new HashMap<>();
    private final Clock clock;

    public LoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    LoginAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /**
     * 비밀번호를 확인하기 전에 부른다. 시도를 하나 세고, 창 안에서 이미 5번 시도했으면 TOO_MANY_REQUESTS 다.
     * 확인한 뒤가 아니라 앞에서 세기 때문에 요청을 동시에 여러 개 보내도 5번을 넘겨 확인하지 않는다.
     */
    public synchronized void acquire(long memberId, String clientIp) {
        Instant now = clock.instant();
        attempts.values().removeIf(old -> !now.isBefore(old.windowEndsAt()));
        Key key = new Key(memberId, clientIp);
        Attempts current = attempts.get(key);
        if (current == null) {
            attempts.put(key, new Attempts(now.plus(WINDOW), 1));
            return;
        }
        if (current.count() >= MAX_ATTEMPTS) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "로그인을 여러 번 틀렸어요. 10분 뒤에 다시 시도해 주세요.");
        }
        attempts.put(key, new Attempts(current.windowEndsAt(), current.count() + 1));
    }

    /** 로그인에 성공하면 부른다. 가끔 틀리는 회원이 막히지 않게 횟수를 지운다. */
    public synchronized void reset(long memberId, String clientIp) {
        attempts.remove(new Key(memberId, clientIp));
    }
}
