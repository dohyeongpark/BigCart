package com.bigcart.server.notification.domain;

import java.time.Duration;

/**
 * 발송 대기열이 밀릴 때 무엇을 받고 무엇을 버리는지.
 * 요청을 처리하는 스레드는 푸시를 직접 보내지 않으므로, 대기열에 못 들어간 푸시는 버려진다(알림함 행은 이미 저장돼 있다).
 */
public final class PushQueuePolicy {

    private PushQueuePolicy() {
    }

    /**
     * 대기열에 queued 건이 있을 때 이 푸시를 받는지.
     * 알림은 가득 찰 때까지 받고, 신호는 절반 넘게 차면 받지 않는다. 밀렸을 때 남은 자리를 알림이 쓰게 하려는 것이다.
     */
    public static boolean accepts(PushKind kind, int queued, int capacity) {
        if (kind == PushKind.SIGNAL) {
            return queued * 2L <= capacity;
        }
        return queued < capacity;
    }

    /** 대기열에서 waited 만큼 기다린 푸시를 버리는지. 딱 maxWait 만큼 기다린 것까지는 보낸다. */
    public static boolean waitedTooLong(Duration waited, Duration maxWait) {
        return waited.compareTo(maxWait) > 0;
    }
}
