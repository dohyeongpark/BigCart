package com.bigcart.server.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.domain.PushDropReason;
import com.bigcart.server.notification.domain.PushKind;
import com.bigcart.server.notification.fcm.FcmDispatcher;
import com.bigcart.server.notification.fcm.FcmSender;
import com.bigcart.server.notification.service.NotificationService;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FCM 이 응답하지 않을 때 요청이 멈추지 않는지 본다. 발송기는 풀어 줄 때까지 돌아오지 않는 가짜다.
 * 고치기 전에는 대기열이 차면 요청 스레드가 커밋 직후 DB 연결을 쥔 채 FCM 을 직접 불러, 연결 풀(10개)이 다 묶이면 서버 전체가 멈췄다.
 * 대기열을 4건으로 줄여 금방 차게 한다. 시드: 고객 2(민지), 승인 쇼퍼 3.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class FcmBacklogIntegrationTest {

    static final long CUSTOMER = 2;
    static final long SHOPPER = 3;
    static final int CAPACITY = 4;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        registry.add("bigcart.fcm.queue-capacity", () -> CAPACITY);
        // 테스트가 끝나고 컨텍스트를 닫을 때 멈춘 발송기를 오래 기다리지 않게 한다
        registry.add("bigcart.fcm.shutdown-wait", () -> "PT0.5S");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NotificationService notificationService;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    FcmDispatcher dispatcher;

    @Autowired
    DataSource dataSource;

    @MockitoBean
    FcmSender fcmSender;

    final CountDownLatch fcmAnswers = new CountDownLatch(1);

    @BeforeEach
    void fcmDoesNotRespond() {
        doAnswer(invocation -> {
            fcmAnswers.await();
            return null;
        }).when(fcmSender).send(any(), any());
        doAnswer(invocation -> {
            fcmAnswers.await();
            return null;
        }).when(fcmSender).sendSilent(any(), any());
        jdbc.update("UPDATE users SET fcm_token = NULL");
        jdbc.update("UPDATE users SET fcm_token = 'minji-device' WHERE id = ?", CUSTOMER);
        jdbc.update("UPDATE users SET fcm_token = 'shopper-device' WHERE id = ?", SHOPPER);
    }

    @AfterEach
    void release() {
        fcmAnswers.countDown();
        await(() -> dispatcher.queued() == 0);
        jdbc.update("UPDATE users SET fcm_token = NULL");
    }

    @Test
    void FCM_이_응답하지_않아도_알림을_보내는_요청은_멈추지_않고_DB_연결도_쥐지_않는다() {
        long ordersBefore = orderCount();
        long droppedBefore = dropped(PushKind.ALERT);

        // 주문 한 건마다 푸시 2건(고객의 "주문이 접수됐어요", 쇼퍼의 "새 주문이 들어왔어요")이 나간다.
        // 발송 스레드 2개가 묶이고 대기열 4건이 찬 뒤에도 주문은 계속 받아야 한다.
        for (int i = 0; i < 8; i++) {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                    assertThat(mvc.post().uri("/api/orders").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"storeId":1,"receiveType":"DELIVERY","address":"대구광역시 북구 복현로 100","latitude":35.8945,
                                     "longitude":128.6205,"items":[{"productId":124,"quantity":2}]}"""))
                            .hasStatus2xxSuccessful());
        }

        assertThat(orderCount() - ordersBefore).isEqualTo(8);
        // 요청이 끝났으면 연결을 돌려준 것이다. 멈춘 발송 스레드는 DB 연결을 쓰지 않는다.
        assertThat(activeConnections()).isZero();
        assertThat(dispatcher.queued()).isEqualTo(CAPACITY);
        // 푸시 16건 가운데 보내는 중 2건, 대기 4건을 뺀 10건은 버려졌다. 알림함에는 8건 모두 남는다
        assertThat(dropped(PushKind.ALERT) - droppedBefore).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ? AND title = '주문이 접수됐어요' "
                + "AND order_id > (SELECT MAX(id) - 8 FROM orders)", Integer.class, CUSTOMER)).isEqualTo(8);

        // 그 상태에서 푸시와 상관없는 요청도, 다른 알림도 바로 끝난다
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                    .hasStatusOk();
            tx.executeWithoutResult(status ->
                    notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "밀린 뒤 알림", "본문", null));
        });
        assertThat(activeConnections()).isZero();
    }

    @Test
    void 대기열이_절반_넘게_찬_동안에는_화면_갱신_신호를_받지_않고_알림은_받는다() {
        // 발송 스레드 2개를 묶고 대기열을 3건(절반 초과)까지 채운다
        for (int i = 0; i < 5; i++) {
            notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "채우는 알림 " + i, "본문", null);
        }
        await(() -> dispatcher.queued() == 3);
        long signalsBefore = dropped(PushKind.SIGNAL);

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                tx.executeWithoutResult(status -> notificationService.refreshSplitRooms(1, List.of(CUSTOMER, SHOPPER))));
        assertThat(dropped(PushKind.SIGNAL) - signalsBefore).isEqualTo(2);
        assertThat(dispatcher.queued()).isEqualTo(3);

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "남은 자리에 드는 알림", "본문", null);
        assertThat(dispatcher.queued()).isEqualTo(4);
    }

    private long dropped(PushKind kind) {
        return dispatcher.stats().droppedCount(kind, PushDropReason.QUEUE_FULL);
    }

    private long orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders", Long.class);
    }

    private int activeConnections() {
        try {
            return dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean().getActiveConnections();
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("5초 안에 조건이 맞지 않았다").isLessThan(deadline);
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }
}
