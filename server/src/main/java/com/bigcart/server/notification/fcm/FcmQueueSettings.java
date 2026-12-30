package com.bigcart.server.notification.fcm;

import java.time.Duration;

/**
 * 발송 대기열 설정. 값과 이유는 application.properties 의 bigcart.fcm 항목에 있다.
 *
 * @param capacity      대기열에 둘 수 있는 푸시 수
 * @param maxWait       대기열에서 이보다 오래 기다린 푸시는 보내지 않고 버린다
 * @param retryDelay    5xx·연결 오류 뒤 다시 보내기까지 기다리는 시간
 * @param shutdownWait  서버가 내려갈 때 대기 중인 푸시를 보내려고 기다리는 시간
 * @param statsInterval 버린 수·실패 수를 모아 로그로 남기는 간격
 */
public record FcmQueueSettings(int capacity, Duration maxWait, Duration retryDelay, Duration shutdownWait,
                               Duration statsInterval) {

    /** 발송 스레드 수. FCM 응답이 늦어도 서로 막지 않게 둘을 둔다. */
    public static final int WORKERS = 2;

    public FcmQueueSettings {
        if (capacity < 1) {
            throw new IllegalArgumentException("bigcart.fcm.queue-capacity 는 1 이상이어야 합니다: " + capacity);
        }
    }
}
