package com.ssafy.bigcart.server.auth.service;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 비밀번호 재설정 인증번호(이메일별)와 재설정 토큰을 메모리에 둔다.
 * 서버가 한 대뿐이고 인증번호는 3분만 쓰므로 DB 테이블을 두지 않는다. 서버를 다시 켜면 인증번호를 다시 받으면 된다.
 * 틀린 횟수 세기가 읽고 고쳐 쓰는 동작이라 동시에 여러 번 틀려도 빠짐없이 세도록 메서드 단위로 잠근다.
 */
@Component
public class PasswordResetStore {

    static final Duration CODE_TTL = Duration.ofMinutes(3);
    static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(10);
    static final int MAX_FAILURES = 5;

    private record PendingCode(long memberId, String code, Instant expiresAt, int failureCount) {
    }

    private record ResetGrant(long memberId, Instant expiresAt) {
    }

    private final Map<String, PendingCode> codes = new HashMap<>();
    private final Map<String, ResetGrant> grants = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public PasswordResetStore() {
        this(Clock.systemUTC());
    }

    PasswordResetStore(Clock clock) {
        this.clock = clock;
    }

    /** 6자리 인증번호를 새로 만든다. 같은 이메일로 받은 이전 인증번호는 버린다. */
    public synchronized String issueCode(String email, long memberId) {
        String code = String.format("%06d", random.nextInt(1_000_000));
        codes.put(email, new PendingCode(memberId, code, clock.instant().plus(CODE_TTL), 0));
        return code;
    }

    /** 인증번호가 맞으면 인증번호를 지우고 일회용 재설정 토큰을 준다. */
    public synchronized String verify(String email, String code) {
        Instant now = clock.instant();
        PendingCode pending = codes.get(email);
        if (pending == null || !now.isBefore(pending.expiresAt())) {
            codes.remove(email);
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
        if (!pending.code().equals(code)) {
            int failures = pending.failureCount() + 1;
            if (failures >= MAX_FAILURES) {
                // 5번 틀리면 인증번호를 버린다. 다음 시도부터는 인증번호를 다시 받아야 한다.
                codes.remove(email);
            } else {
                codes.put(email, new PendingCode(pending.memberId(), pending.code(), pending.expiresAt(), failures));
            }
            throw new BusinessException(ErrorCode.INVALID_VERIFICATION_CODE);
        }
        codes.remove(email);
        String resetToken = UUID.randomUUID().toString();
        grants.put(resetToken, new ResetGrant(pending.memberId(), now.plus(RESET_TOKEN_TTL)));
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
}
