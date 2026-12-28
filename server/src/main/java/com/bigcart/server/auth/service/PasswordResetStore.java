package com.bigcart.server.auth.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 비밀번호 재설정 인증번호(회원별)와 재설정 토큰을 메모리에 둔다.
 * 서버가 한 대뿐이고 인증번호는 3분만 쓰므로 DB 테이블을 두지 않는다. 서버를 다시 켜면 인증번호를 다시 받으면 된다.
 * 회원마다 10분 창을 두고, 그 안에서 인증번호는 3번까지 보내고 틀린 확인은 인증번호를 다시 받아도 합쳐 5번까지 받는다.
 * 키는 요청에 온 이메일 글자가 아니라 회원 id 다. DB(utf8mb4_0900_ai_ci)는 admin 과 ádmin 을 같은 이메일로 보는데
 * 글자를 키로 쓰면 표기만 바꿔 창을 새로 얻을 수 있다.
 * 가입된 회원만 들어오므로 지난 창을 따로 지우지 않는다.
 * 횟수 세기가 읽고 고쳐 쓰는 동작이라 동시에 요청이 와도 빠짐없이 세도록 메서드 단위로 잠근다.
 */
@Component
public class PasswordResetStore {

    static final Duration CODE_TTL = Duration.ofMinutes(3);
    static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(10);
    static final Duration LIMIT_WINDOW = Duration.ofMinutes(10);
    static final int MAX_REQUESTS = 3;
    static final int MAX_FAILURES = 5;

    private record PendingCode(String code, Instant expiresAt) {
    }

    /** 회원 한 명의 10분 창에서 보낸 인증번호 수와 틀린 횟수. 창이 끝나면 0부터 다시 센다. */
    private record Attempts(Instant windowEndsAt, int requests, int failures) {

        Attempts withRequest() {
            return new Attempts(windowEndsAt, requests + 1, failures);
        }

        Attempts withoutRequest() {
            return new Attempts(windowEndsAt, Math.max(0, requests - 1), failures);
        }

        Attempts withFailure() {
            return new Attempts(windowEndsAt, requests, failures + 1);
        }
    }

    private record ResetGrant(long memberId, Instant expiresAt) {
    }

    private final Map<Long, PendingCode> codes = new HashMap<>();
    private final Map<Long, Attempts> attempts = new HashMap<>();
    private final Map<String, ResetGrant> grants = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public PasswordResetStore() {
        this(Clock.systemUTC());
    }

    PasswordResetStore(Clock clock) {
        this.clock = clock;
    }

    /**
     * 6자리 인증번호를 새로 만든다. 같은 회원이 받은 이전 인증번호는 버린다.
     * 10분 창 안에서 이미 3번 받았거나 합쳐 5번 틀렸으면 TOO_MANY_REQUESTS 이고, 호출한 쪽은 메일을 보내지 않는다.
     */
    public synchronized String issueCode(long memberId) {
        Instant now = clock.instant();
        Attempts current = attemptsOf(memberId, now);
        if (current.requests() >= MAX_REQUESTS || current.failures() >= MAX_FAILURES) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        attempts.put(memberId, current.withRequest());
        String code = String.format("%06d", random.nextInt(1_000_000));
        codes.put(memberId, new PendingCode(code, now.plus(CODE_TTL)));
        return code;
    }

    /**
     * 방금 만든 인증번호를 보내지 못했을 때 부른다. 인증번호를 버리고 받은 횟수도 하나 되돌린다.
     * 메일 장애 때문에 회원이 한 통도 못 받고 10분 동안 막히지 않게 한다.
     */
    public synchronized void cancelIssue(long memberId) {
        codes.remove(memberId);
        Attempts current = attempts.get(memberId);
        if (current != null) {
            attempts.put(memberId, current.withoutRequest());
        }
    }

    /** 인증번호가 맞으면 인증번호를 지우고 일회용 재설정 토큰을 준다. */
    public synchronized String verify(long memberId, String code) {
        Instant now = clock.instant();
        PendingCode pending = codes.get(memberId);
        if (pending == null || !now.isBefore(pending.expiresAt())) {
            codes.remove(memberId);
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
        if (!pending.code().equals(code)) {
            Attempts failed = attemptsOf(memberId, now).withFailure();
            attempts.put(memberId, failed);
            if (failed.failures() >= MAX_FAILURES) {
                // 합쳐 5번 틀리면 인증번호를 버린다. 창이 끝날 때까지 새 인증번호도 주지 않는다.
                codes.remove(memberId);
            }
            throw new BusinessException(ErrorCode.INVALID_VERIFICATION_CODE);
        }
        codes.remove(memberId);
        String resetToken = UUID.randomUUID().toString();
        grants.put(resetToken, new ResetGrant(memberId, now.plus(RESET_TOKEN_TTL)));
        return resetToken;
    }

    /** 재설정 토큰을 써서 회원 id 를 돌려준다. 토큰은 한 번만 쓸 수 있다. */
    public synchronized long consumeResetToken(String resetToken) {
        ResetGrant grant = grants.remove(resetToken);
        if (grant == null || !clock.instant().isBefore(grant.expiresAt())) {
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
        return grant.memberId();
    }

    /** 회원의 지금 창. 없거나 끝났으면 지금부터 10분짜리 새 창이다. */
    private Attempts attemptsOf(long memberId, Instant now) {
        Attempts current = attempts.get(memberId);
        if (current == null || !now.isBefore(current.windowEndsAt())) {
            return new Attempts(now.plus(LIMIT_WINDOW), 0, 0);
        }
        return current;
    }
}
