package com.bigcart.server.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PushQueuePolicyTest {

    static final int CAPACITY = 1000;

    @Test
    void 알림은_대기열이_가득_찰_때까지_받는다() {
        assertThat(PushQueuePolicy.accepts(PushKind.ALERT, 0, CAPACITY)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.ALERT, 501, CAPACITY)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.ALERT, 999, CAPACITY)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.ALERT, 1000, CAPACITY)).isFalse();
    }

    @Test
    void 신호는_대기열이_절반을_넘으면_받지_않는다() {
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 0, CAPACITY)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 500, CAPACITY)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 501, CAPACITY)).isFalse();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 1000, CAPACITY)).isFalse();
    }

    @Test
    void 대기열_크기가_홀수여도_절반을_넘을_때부터_신호를_받지_않는다() {
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 2, 5)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 3, 5)).isFalse();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 0, 1)).isTrue();
        assertThat(PushQueuePolicy.accepts(PushKind.SIGNAL, 1, 1)).isFalse();
    }

    @Test
    void 정한_시간보다_오래_기다린_푸시만_버린다() {
        Duration oneMinute = Duration.ofMinutes(1);

        assertThat(PushQueuePolicy.waitedTooLong(Duration.ofSeconds(59), oneMinute)).isFalse();
        assertThat(PushQueuePolicy.waitedTooLong(Duration.ofSeconds(60), oneMinute)).isFalse();
        assertThat(PushQueuePolicy.waitedTooLong(Duration.ofSeconds(60).plusNanos(1), oneMinute)).isTrue();
    }
}
