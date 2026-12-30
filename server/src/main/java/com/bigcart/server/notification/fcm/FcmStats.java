package com.bigcart.server.notification.fcm;

import com.bigcart.server.notification.domain.PushDropReason;
import com.bigcart.server.notification.domain.PushKind;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 발송 결과를 센다. 버리거나 실패할 때마다 로그를 한 줄씩 남기면 밀렸을 때 로그가 넘치므로,
 * 여기에 세어 두고 {@link FcmDispatcher} 가 일정 간격으로 {@link #summarySinceLast()} 를 한 줄로 남긴다.
 */
public class FcmStats {

    private final AtomicLong sent = new AtomicLong();
    private final AtomicLong retryableFailures = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong tokensRemoved = new AtomicLong();
    private final AtomicLong[][] dropped = new AtomicLong[PushKind.values().length][PushDropReason.values().length];
    private volatile String lastFailure;

    /** 지난번 요약 때의 값. 요약은 그 뒤로 늘어난 만큼만 적는다. */
    private long[] reported;

    public FcmStats() {
        for (AtomicLong[] row : dropped) {
            for (int i = 0; i < row.length; i++) {
                row[i] = new AtomicLong();
            }
        }
        reported = snapshot();
    }

    void sent() {
        sent.incrementAndGet();
    }

    void dropped(PushKind kind, PushDropReason reason) {
        dropped[kind.ordinal()][reason.ordinal()].incrementAndGet();
    }

    void failed(FcmSendException.Kind kind, String summary) {
        (kind == FcmSendException.Kind.RETRYABLE ? retryableFailures : rejected).incrementAndGet();
        lastFailure = summary;
    }

    void tokenRemoved() {
        tokensRemoved.incrementAndGet();
    }

    /** 서버가 뜬 뒤로 보낸 수. */
    public long sentCount() {
        return sent.get();
    }

    /** 서버가 뜬 뒤로 이 종류·사유로 버린 수. */
    public long droppedCount(PushKind kind, PushDropReason reason) {
        return dropped[kind.ordinal()][reason.ordinal()].get();
    }

    /** 서버가 뜬 뒤로 5xx·연결 오류로 실패한 발송 수(다시 보낸 것도 한 번씩 센다). */
    public long retryableFailureCount() {
        return retryableFailures.get();
    }

    /** 서버가 뜬 뒤로 4xx 로 거절된 발송 수. 토큰을 지운 건은 따로 센다. */
    public long rejectedCount() {
        return rejected.get();
    }

    /** 서버가 뜬 뒤로 FCM 이 죽었다고 답해 지운 토큰 수. */
    public long tokensRemovedCount() {
        return tokensRemoved.get();
    }

    /**
     * 지난번에 부른 뒤로 버리거나 실패하거나 토큰을 지운 것이 있으면 한 줄 요약을, 없으면 null 을 준다.
     * 보내기만 잘 된 동안에는 로그를 남기지 않는다.
     */
    synchronized String summarySinceLast() {
        long[] now = snapshot();
        long[] diff = new long[now.length];
        boolean trouble = false;
        for (int i = 0; i < now.length; i++) {
            diff[i] = now[i] - reported[i];
            trouble |= i > 0 && diff[i] > 0;
        }
        reported = now;
        if (!trouble) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        parts.add("보냄 " + diff[0]);
        int index = 4;
        for (PushKind kind : PushKind.values()) {
            for (PushDropReason reason : PushDropReason.values()) {
                if (diff[index] > 0) {
                    parts.add("버림(" + kind.label() + "·" + reason.label() + ") " + diff[index]);
                }
                index++;
            }
        }
        if (diff[1] > 0) {
            parts.add("실패(5xx·연결 오류) " + diff[1]);
        }
        if (diff[2] > 0) {
            parts.add("실패(4xx 거절) " + diff[2]);
        }
        if (diff[3] > 0) {
            parts.add("지운 토큰 " + diff[3]);
        }
        if ((diff[1] > 0 || diff[2] > 0) && lastFailure != null) {
            parts.add("마지막 실패: " + lastFailure);
        }
        return String.join(", ", parts);
    }

    /** {보냄, 5xx·연결 오류, 4xx, 지운 토큰, 버림(종류 × 사유)...} */
    private long[] snapshot() {
        long[] values = new long[4 + PushKind.values().length * PushDropReason.values().length];
        values[0] = sent.get();
        values[1] = retryableFailures.get();
        values[2] = rejected.get();
        values[3] = tokensRemoved.get();
        int index = 4;
        for (AtomicLong[] row : dropped) {
            for (AtomicLong count : row) {
                values[index++] = count.get();
            }
        }
        return values;
    }
}
