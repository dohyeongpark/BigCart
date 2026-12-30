package com.bigcart.server.notification.fcm;

import com.bigcart.server.notification.domain.PushDropReason;
import com.bigcart.server.notification.domain.PushQueuePolicy;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 푸시를 대기열에 넣고 발송 스레드에서 보낸다. 요청을 처리하는 스레드는 넣기만 하고 바로 돌아간다.
 *
 * <ul>
 *   <li>대기열에 자리가 없으면 버린다. 요청 스레드가 대신 보내지 않는다(커밋 직후라 DB 연결을 쥔 채 FCM 을 기다리게 된다).
 *       무엇을 받고 버리는지는 {@link PushQueuePolicy}.</li>
 *   <li>대기열에서 오래 기다린 푸시는 보내지 않는다. 늦게 울리는 "새 주문이 들어왔어요"는 의미가 없다.</li>
 *   <li>5xx·연결 오류는 잠시 뒤 한 번 더 보내고, 4xx 는 다시 보내지 않는다. FCM 이 토큰이 죽었다고 답하면 그 토큰을 지운다.</li>
 *   <li>서버가 내려갈 때는 대기 중인 푸시를 정해진 시간까지 보내고 끝낸다.</li>
 * </ul>
 * 버린 수와 실패 수는 건마다 로그로 남기지 않고 {@link FcmStats} 에 세어 일정 간격으로 한 줄씩 남긴다.
 */
public class FcmDispatcher implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(FcmDispatcher.class);
    /** 처음 한 번과 다시 보내기 한 번. */
    private static final int MAX_ATTEMPTS = 2;

    private final FcmSender sender;
    private final BiConsumer<Long, String> deadTokenRemover;
    private final FcmQueueSettings settings;
    private final FcmStats stats = new FcmStats();
    private final ThreadPoolExecutor workers;
    /** 다시 보내기를 기다리는 푸시와 로그 요약을 맡는 스레드. 여기서는 FCM 을 부르지 않는다. */
    private final ScheduledThreadPoolExecutor timer;
    /** 다시 보내기를 기다리는 푸시. 서버가 내려갈 때 못 보낸 것으로 세려고 따로 든다. */
    private final Set<Job> waitingRetries = ConcurrentHashMap.newKeySet();

    /**
     * @param deadTokenRemover FCM 이 죽었다고 답한 (회원 번호, 토큰)을 받아 저장된 토큰을 지운다. 그사이 새 토큰이 등록됐으면 지우지 않아야 한다
     */
    public FcmDispatcher(FcmSender sender, BiConsumer<Long, String> deadTokenRemover, FcmQueueSettings settings) {
        this.sender = sender;
        this.deadTokenRemover = deadTokenRemover;
        this.settings = settings;
        this.workers = new ThreadPoolExecutor(FcmQueueSettings.WORKERS, FcmQueueSettings.WORKERS,
                0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(settings.capacity()), threads("fcm-"),
                (task, executor) -> drop((Job) task,
                        executor.isShutdown() ? PushDropReason.SHUTTING_DOWN : PushDropReason.QUEUE_FULL));
        this.timer = new ScheduledThreadPoolExecutor(1, threads("fcm-timer-"));
        this.timer.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.timer.setRemoveOnCancelPolicy(true);
        long interval = settings.statsInterval().toMillis();
        this.timer.scheduleWithFixedDelay(this::logSummary, interval, interval, TimeUnit.MILLISECONDS);
    }

    /** 대기열에 넣는다. 기다리지도 예외를 던지지도 않는다. 자리가 없으면 버리고 센다. */
    public void submit(FcmPush push) {
        enqueue(new Job(push, System.nanoTime(), 1));
    }

    public FcmStats stats() {
        return stats;
    }

    /** 지금 대기열에서 기다리는 푸시 수(보내는 중인 것은 뺀다). */
    public int queued() {
        return workers.getQueue().size();
    }

    private void enqueue(Job job) {
        if (!PushQueuePolicy.accepts(job.push.kind(), workers.getQueue().size(), settings.capacity())) {
            drop(job, PushDropReason.QUEUE_FULL);
            return;
        }
        workers.execute(job); // 자리가 없거나 종료 중이면 위의 거절 처리기가 버리고 센다
    }

    private void drop(Job job, PushDropReason reason) {
        stats.dropped(job.push.kind(), reason);
    }

    /** 다시 보내기를 기다리다 서버가 내려가 못 보낸 푸시. 예약 작업과 종료 처리가 겹쳐도 한 번만 센다. */
    private void dropWaitingRetry(Job retry) {
        if (waitingRetries.remove(retry)) {
            drop(retry, PushDropReason.SHUTTING_DOWN);
        }
    }

    private void send(Job job) {
        Duration waited = Duration.ofNanos(System.nanoTime() - job.createdAtNanos);
        if (PushQueuePolicy.waitedTooLong(waited, settings.maxWait())) {
            drop(job, PushDropReason.WAITED_TOO_LONG);
            return;
        }
        FcmPush push = job.push;
        try {
            if (push.highPriority()) {
                sender.send(push.token(), push.data());
            } else {
                sender.sendSilent(push.token(), push.data());
            }
            stats.sent();
        } catch (FcmSendException e) {
            failed(job, e.kind(), e.getMessage());
        } catch (RuntimeException e) {
            // 발송기가 종류를 알려 주지 않은 오류는 연결 오류로 보고 한 번 더 보낸다. 메시지는 내용이 섞일 수 있어 종류만 남긴다.
            failed(job, FcmSendException.Kind.RETRYABLE, e.getClass().getSimpleName());
        }
    }

    private void failed(Job job, FcmSendException.Kind kind, String summary) {
        if (kind == FcmSendException.Kind.TOKEN_GONE) {
            removeDeadToken(job.push);
            return;
        }
        stats.failed(kind, summary);
        if (kind != FcmSendException.Kind.RETRYABLE || job.attempt >= MAX_ATTEMPTS) {
            return;
        }
        Job retry = new Job(job.push, job.createdAtNanos, job.attempt + 1);
        waitingRetries.add(retry);
        try {
            timer.schedule(() -> {
                if (waitingRetries.remove(retry)) {
                    enqueue(retry);
                }
            }, settings.retryDelay().toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException shuttingDown) {
            dropWaitingRetry(retry);
        }
    }

    private void removeDeadToken(FcmPush push) {
        try {
            deadTokenRemover.accept(push.userId(), push.token());
            stats.tokenRemoved();
        } catch (RuntimeException e) {
            // 못 지워도 다음 발송 때 FCM 이 같은 답을 주므로 그때 다시 지운다.
            stats.failed(FcmSendException.Kind.REJECTED, "죽은 토큰을 지우지 못함: " + e.getClass().getSimpleName());
        }
    }

    private void logSummary() {
        String summary = stats.summarySinceLast();
        if (summary != null) {
            log.warn("FCM 발송 요약(지난 {}초): {}", settings.statsInterval().toSeconds(), summary);
        }
    }

    /**
     * 서버가 내려갈 때 부른다. 새 푸시를 받지 않고, 대기 중인 푸시를 shutdownWait 까지 보낸 뒤 끝낸다.
     * 그때까지 못 보낸 것과 다시 보내기를 기다리던 것은 버리고 센다.
     */
    @Override
    public void close() {
        timer.shutdownNow();
        List.copyOf(waitingRetries).forEach(this::dropWaitingRetry);
        workers.shutdown();
        try {
            if (!workers.awaitTermination(settings.shutdownWait().toMillis(), TimeUnit.MILLISECONDS)) {
                workers.shutdownNow().forEach(task -> drop((Job) task, PushDropReason.SHUTTING_DOWN));
            }
        } catch (InterruptedException e) {
            workers.shutdownNow().forEach(task -> drop((Job) task, PushDropReason.SHUTTING_DOWN));
            Thread.currentThread().interrupt();
        }
        String summary = stats.summarySinceLast();
        if (summary != null) {
            log.warn("FCM 발송 요약(종료): {}", summary);
        }
    }

    private static ThreadFactory threads(String prefix) {
        AtomicInteger number = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, prefix + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    /** 대기열에 든 푸시 한 건. createdAtNanos 는 처음 넣은 때라 다시 보낼 때도 그대로 둔다. */
    private final class Job implements Runnable {

        private final FcmPush push;
        private final long createdAtNanos;
        private final int attempt;

        private Job(FcmPush push, long createdAtNanos, int attempt) {
            this.push = push;
            this.createdAtNanos = createdAtNanos;
            this.attempt = attempt;
        }

        @Override
        public void run() {
            send(this);
        }
    }
}
