package com.bigcart.server.review.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 외부 AI 호출 차단기. 상품을 가리지 않고 요약 생성이 연달아 threshold 번 실패하면 pause 동안 아무 상품도 만들지 않는다.
 * 멈춘 시간이 지나면 한 번 해 보고, 또 실패하면 곧바로 다시 멈춘다(성공해야 연속 실패 수가 0 이 된다).
 * AI 서비스가 죽었거나 응답 모양이 바뀌었을 때 상품 수만큼 실패 호출이 나가는 것을 막는다.
 */
public final class SummaryCircuitBreaker {

    private final int threshold;
    private final Duration pause;
    private int consecutiveFailures;
    private Instant openUntil;

    /**
     * @param threshold 연속 실패 몇 번에 멈출지. 0 이하면 차단기를 쓰지 않는다
     * @param pause     멈추는 시간
     */
    public SummaryCircuitBreaker(int threshold, Duration pause) {
        this.threshold = threshold;
        this.pause = pause;
    }

    /** 지금 멈춰 있는지. */
    public synchronized boolean isOpen(Instant now) {
        return openUntil != null && now.isBefore(openUntil);
    }

    /** 실패를 하나 센다. 이번 실패로 멈추게 됐으면 true. */
    public synchronized boolean recordFailure(Instant now) {
        consecutiveFailures++;
        if (threshold > 0 && consecutiveFailures >= threshold) {
            openUntil = now.plus(pause);
            return true;
        }
        return false;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openUntil = null;
    }
}
