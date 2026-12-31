package com.bigcart.server.notification.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.bigcart.server.notification.domain.PushDropReason;
import com.bigcart.server.notification.domain.PushKind;
import com.bigcart.server.notification.fcm.FcmSendException.Kind;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Spring 없이 대기열만 본다. 발송기는 멈추거나 실패하게 만들 수 있는 가짜다. */
class FcmDispatcherTest {

    static final Duration LONG = Duration.ofMinutes(1);

    final FakeSender sender = new FakeSender();
    final List<String> removedTokens = new CopyOnWriteArrayList<>();
    FcmDispatcher dispatcher;

    @AfterEach
    void close() {
        sender.release();
        if (dispatcher != null) {
            dispatcher.close();
        }
    }

    private FcmDispatcher dispatcher(int capacity, Duration maxWait, Duration retryDelay, Duration shutdownWait) {
        dispatcher = new FcmDispatcher(sender, (userId, token) -> removedTokens.add(userId + ":" + token),
                new FcmQueueSettings(capacity, maxWait, retryDelay, shutdownWait, LONG));
        return dispatcher;
    }

    private static FcmPush alert(String token) {
        return new FcmPush(7, token, Map.of("type", "ORDER_STATUS_CHANGED", "title", "새 주문이 들어왔어요"), true);
    }

    private static FcmPush signal(String token) {
        return new FcmPush(7, token, Map.of("type", "SPLIT_ROOM_CHANGED", "roomId", "1"), false);
    }

    // ---- 대기열 ----

    @Test
    void 푸시는_넣은_스레드가_아니라_발송_스레드에서_우선순위에_맞게_보낸다() {
        dispatcher(10, LONG, LONG, LONG);

        dispatcher.submit(alert("a"));
        dispatcher.submit(signal("b"));

        // 가짜 발송기는 호출을 먼저 기록하고 돌아간다. 보낸 수는 그 뒤에 올라가므로 보낸 수를 기다린다.
        await(() -> dispatcher.stats().sentCount() == 2);
        assertThat(sender.calls).containsExactlyInAnyOrder("send a", "sendSilent b");
        assertThat(sender.threads).allMatch(name -> name.startsWith("fcm-"));
        assertThat(dispatcher.stats().sentCount()).isEqualTo(2);
    }

    @Test
    void 발송기가_응답하지_않아도_넣는_쪽은_멈추지_않고_넘치는_알림은_버린다() {
        dispatcher(4, LONG, LONG, Duration.ofMillis(200));
        sender.block();

        // 발송 스레드 2개가 멈춘 발송기에 묶이고, 4건이 대기열에 서고, 나머지 4건은 버려진다
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (int i = 0; i < 10; i++) {
                dispatcher.submit(alert("device-" + i));
            }
        });

        assertThat(dispatcher.queued()).isEqualTo(4);
        assertThat(dispatcher.stats().droppedCount(PushKind.ALERT, PushDropReason.QUEUE_FULL)).isEqualTo(4);
        assertThat(sender.threads).allMatch(name -> name.startsWith("fcm-"));

        sender.release();
        await(() -> dispatcher.stats().sentCount() == 6);
        assertThat(sender.calls).containsExactlyInAnyOrder(
                "send device-0", "send device-1", "send device-2", "send device-3", "send device-4", "send device-5");
    }

    @Test
    void 대기열이_절반_넘게_차면_신호부터_버리고_알림은_가득_찰_때까지_받는다() {
        dispatcher(4, LONG, LONG, Duration.ofMillis(200));
        sender.block();
        dispatcher.submit(alert("busy-1"));
        dispatcher.submit(alert("busy-2"));
        await(() -> sender.calls.size() == 2); // 발송 스레드 둘이 묶였다

        dispatcher.submit(signal("s1"));
        dispatcher.submit(signal("s2"));
        dispatcher.submit(signal("s3")); // 딱 절반(2건)일 때까지는 받는다
        dispatcher.submit(signal("s4")); // 3건이 서 있어 절반을 넘었다
        assertThat(dispatcher.queued()).isEqualTo(3);
        assertThat(dispatcher.stats().droppedCount(PushKind.SIGNAL, PushDropReason.QUEUE_FULL)).isEqualTo(1);

        dispatcher.submit(alert("a1")); // 알림은 남은 한 자리에 들어간다
        dispatcher.submit(alert("a2"));
        assertThat(dispatcher.queued()).isEqualTo(4);
        assertThat(dispatcher.stats().droppedCount(PushKind.ALERT, PushDropReason.QUEUE_FULL)).isEqualTo(1);

        sender.release();
        await(() -> dispatcher.stats().sentCount() == 6);
        assertThat(sender.calls).doesNotContain("sendSilent s4", "send a2");
    }

    @Test
    void 대기열에서_오래_기다린_푸시는_보내지_않고_버린다() throws InterruptedException {
        dispatcher(10, Duration.ofMillis(150), LONG, Duration.ofMillis(200));
        sender.block();
        dispatcher.submit(alert("busy-1"));
        dispatcher.submit(alert("busy-2"));
        await(() -> sender.calls.size() == 2);
        dispatcher.submit(alert("late"));
        dispatcher.submit(signal("late-signal"));

        Thread.sleep(400);
        sender.release();

        await(() -> dispatcher.stats().droppedCount(PushKind.ALERT, PushDropReason.WAITED_TOO_LONG) == 1
                && dispatcher.stats().droppedCount(PushKind.SIGNAL, PushDropReason.WAITED_TOO_LONG) == 1);
        assertThat(sender.calls).containsExactlyInAnyOrder("send busy-1", "send busy-2");
    }

    // ---- 실패 ----

    @Test
    void 연결_오류와_5xx_는_잠시_뒤_한_번만_더_보낸다() throws InterruptedException {
        dispatcher(10, LONG, Duration.ofMillis(200), LONG);
        sender.fail("down", new FcmSendException(Kind.RETRYABLE, "HTTP 503 UNAVAILABLE"));

        dispatcher.submit(alert("down"));

        await(() -> sender.calls.size() == 1);
        Thread.sleep(100);
        assertThat(sender.calls).hasSize(1); // 바로 다시 보내지 않는다
        await(() -> dispatcher.stats().retryableFailureCount() == 2);
        Thread.sleep(400);
        assertThat(sender.calls).containsExactly("send down", "send down");
        assertThat(dispatcher.stats().retryableFailureCount()).isEqualTo(2);
        assertThat(dispatcher.stats().sentCount()).isZero();
    }

    @Test
    void 다시_보내서_성공하면_보낸_것으로_센다() {
        dispatcher(10, LONG, Duration.ofMillis(50), LONG);
        sender.failOnce("flaky", new FcmSendException(Kind.RETRYABLE, "연결 오류(HttpTimeoutException)"));

        dispatcher.submit(signal("flaky"));

        await(() -> dispatcher.stats().sentCount() == 1);
        assertThat(sender.calls).containsExactly("sendSilent flaky", "sendSilent flaky");
        assertThat(dispatcher.stats().retryableFailureCount()).isEqualTo(1);
    }

    @Test
    void 거절된_4xx_는_다시_보내지_않는다() throws InterruptedException {
        dispatcher(10, LONG, Duration.ofMillis(50), LONG);
        sender.fail("bad", new FcmSendException(Kind.REJECTED, "HTTP 400"));

        dispatcher.submit(alert("bad"));

        await(() -> dispatcher.stats().rejectedCount() == 1);
        Thread.sleep(300);
        assertThat(sender.calls).containsExactly("send bad");
        assertThat(removedTokens).isEmpty();
    }

    @Test
    void FCM_이_죽은_토큰이라고_답하면_그_회원의_토큰을_지우고_다시_보내지_않는다() throws InterruptedException {
        dispatcher(10, LONG, Duration.ofMillis(50), LONG);
        sender.fail("gone", new FcmSendException(Kind.TOKEN_GONE, "HTTP 404 UNREGISTERED"));

        dispatcher.submit(alert("gone"));

        await(() -> dispatcher.stats().tokensRemovedCount() == 1);
        Thread.sleep(300);
        assertThat(removedTokens).containsExactly("7:gone");
        assertThat(sender.calls).containsExactly("send gone");
    }

    @Test
    void 발송기가_종류를_알려_주지_않은_오류는_한_번_더_보낸다() {
        dispatcher(10, LONG, Duration.ofMillis(50), LONG);
        sender.fail("odd", new IllegalStateException("예상하지 못한 오류"));

        dispatcher.submit(alert("odd"));

        // 호출 기록은 실패를 세기 전에 남는다. 다시 보낸 뒤의 실패 수를 기다린다.
        await(() -> dispatcher.stats().retryableFailureCount() == 2);
        assertThat(sender.calls).hasSize(2);
        assertThat(dispatcher.stats().retryableFailureCount()).isEqualTo(2);
    }

    // ---- 종료 ----

    @Test
    void 서버가_내려갈_때_대기_중인_푸시를_보내고_끝낸다() {
        dispatcher(10, LONG, LONG, Duration.ofSeconds(5));
        sender.delayMillis = 50;
        for (int i = 0; i < 6; i++) {
            dispatcher.submit(alert("device-" + i));
        }

        dispatcher.close();

        assertThat(dispatcher.stats().sentCount()).isEqualTo(6);
        // 내려간 뒤에 들어온 푸시는 받지 않고 센다
        dispatcher.submit(signal("after"));
        assertThat(dispatcher.stats().droppedCount(PushKind.SIGNAL, PushDropReason.SHUTTING_DOWN)).isEqualTo(1);
        assertThat(sender.calls).doesNotContain("sendSilent after");
    }

    @Test
    void 내려갈_때_정한_시간까지_못_보낸_푸시는_버리고_끝낸다() {
        dispatcher(10, LONG, LONG, Duration.ofMillis(200));
        sender.block();
        for (int i = 0; i < 5; i++) {
            dispatcher.submit(alert("device-" + i));
        }
        await(() -> sender.calls.size() == 2);

        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> dispatcher.close());

        // 대기열의 3건은 바로, 보내던 2건은 발송이 끊긴 뒤에 못 보낸 것으로 센다
        await(() -> dispatcher.stats().droppedCount(PushKind.ALERT, PushDropReason.SHUTTING_DOWN) == 5);
        assertThat(dispatcher.stats().sentCount()).isZero();
    }

    @Test
    void 다시_보내기를_기다리던_푸시는_내려갈_때_버린다() {
        dispatcher(10, LONG, LONG, Duration.ofMillis(200));
        sender.fail("down", new FcmSendException(Kind.RETRYABLE, "HTTP 500 INTERNAL"));
        dispatcher.submit(alert("down"));
        await(() -> dispatcher.stats().retryableFailureCount() == 1);

        dispatcher.close();

        assertThat(dispatcher.stats().droppedCount(PushKind.ALERT, PushDropReason.SHUTTING_DOWN)).isEqualTo(1);
        assertThat(sender.calls).containsExactly("send down");
    }

    // ---- 로그 요약 ----

    @Test
    void 버린_수와_실패_수는_건마다가_아니라_모아서_한_줄로_남긴다() {
        FcmStats stats = new FcmStats();
        stats.sent();
        assertThat(stats.summarySinceLast()).as("보내기만 잘 되면 남기지 않는다").isNull();

        stats.sent();
        stats.dropped(PushKind.SIGNAL, PushDropReason.QUEUE_FULL);
        stats.dropped(PushKind.SIGNAL, PushDropReason.QUEUE_FULL);
        stats.dropped(PushKind.ALERT, PushDropReason.WAITED_TOO_LONG);
        stats.failed(Kind.RETRYABLE, "HTTP 503 UNAVAILABLE");
        stats.failed(Kind.REJECTED, "HTTP 400");
        stats.tokenRemoved();

        assertThat(stats.summarySinceLast()).isEqualTo("보냄 1, 버림(알림·오래 기다림) 1, 버림(신호·대기열 참) 2, "
                + "실패(5xx·연결 오류) 1, 실패(4xx 거절) 1, 지운 토큰 1, 마지막 실패: HTTP 400");
        assertThat(stats.summarySinceLast()).as("이미 남긴 것은 다시 남기지 않는다").isNull();
        assertThat(stats.droppedCount(PushKind.SIGNAL, PushDropReason.QUEUE_FULL)).as("누적 수는 그대로다").isEqualTo(2);
    }

    // ---- 도구 ----

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("5초 안에 조건이 맞지 않았다");
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    /** 부른 기록을 남기고, 멈추거나(block) 늦게 답하거나 실패하게 만들 수 있는 발송기. */
    static class FakeSender implements FcmSender {

        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<String> threads = new CopyOnWriteArrayList<>();
        final Map<String, RuntimeException> failures = new ConcurrentHashMap<>();
        final List<String> failOnce = new ArrayList<>();
        volatile CountDownLatch gate = new CountDownLatch(0);
        volatile long delayMillis;

        void block() {
            gate = new CountDownLatch(1);
        }

        void release() {
            gate.countDown();
        }

        void fail(String token, RuntimeException e) {
            failures.put(token, e);
        }

        synchronized void failOnce(String token, RuntimeException e) {
            failures.put(token, e);
            failOnce.add(token);
        }

        @Override
        public void send(String deviceToken, Map<String, String> data) {
            call("send", deviceToken);
        }

        @Override
        public void sendSilent(String deviceToken, Map<String, String> data) {
            call("sendSilent", deviceToken);
        }

        private void call(String method, String token) {
            calls.add(method + " " + token);
            threads.add(Thread.currentThread().getName());
            try {
                gate.await();
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                throw new IllegalStateException("발송이 끊겼다", e);
            }
            RuntimeException failure = failures.get(token);
            if (failure != null) {
                synchronized (this) {
                    if (failOnce.remove(token)) {
                        failures.remove(token);
                    }
                }
                throw failure;
            }
        }
    }
}
