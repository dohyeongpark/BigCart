package com.bigcart.server.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.fcm.FcmDispatcher;
import com.bigcart.server.notification.fcm.FcmSendException;
import com.bigcart.server.notification.fcm.FcmSender;
import com.bigcart.server.notification.service.NotificationCleanupScheduler;
import com.bigcart.server.notification.service.NotificationService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

/** 내 정보·FCM 토큰·알림함 통합 테스트. 시드: 고객 2(민지), 승인 쇼퍼 3. FCM 발송기는 가짜로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class NotificationApiIntegrationTest {

    static final long CUSTOMER = 2;
    static final long SHOPPER = 3;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NotificationService notificationService;

    @Autowired
    NotificationCleanupScheduler cleanupScheduler;

    @Autowired
    FcmDispatcher dispatcher;

    @Autowired
    TransactionTemplate tx;

    @MockitoBean
    FcmSender fcmSender;

    @Test
    void 내_정보를_보고_FCM_토큰을_등록한다() {
        assertThat(mvc.get().uri("/api/members/me").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.email").isEqualTo("minji@bigcart.test");
                    json.assertThat().extractingPath("$.role").isEqualTo("CUSTOMER");
                    // 시드: 민지는 받은 주문 2건 → Stamp 2개, 웰컴 등급, 실버까지 1개
                    json.assertThat().extractingPath("$.stampCount").isEqualTo(2);
                    json.assertThat().extractingPath("$.grade").isEqualTo("WELCOME");
                    json.assertThat().extractingPath("$.stampsToNextGrade").isEqualTo(1);
                });

        assertThat(mvc.put().uri("/api/members/me/fcm-token")
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"minji-device\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject("SELECT fcm_token FROM users WHERE id = 2", String.class))
                .isEqualTo("minji-device");
    }

    @Test
    void 같은_폰에서_다른_계정으로_토큰을_등록하면_앞_계정_알림은_그_폰으로_가지_않는다() {
        registerFcmToken(CUSTOMER, "CUSTOMER", "shared-device");
        // 같은 폰에서 로그아웃 없이 쇼퍼 계정으로 로그인했다
        registerFcmToken(SHOPPER, "SHOPPER", "shared-device");

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "민지 알림", "민지 주문", null);
        notificationService.notify(SHOPPER, NotificationType.STATUS_CHANGED, "쇼퍼 알림", "쇼퍼 주문", null);

        verify(fcmSender, timeout(2000)).send(eq("shared-device"), argThat(data -> "쇼퍼 알림".equals(data.get("title"))));
        verify(fcmSender, after(500).never()).send(eq("shared-device"), argThat(data -> "민지 알림".equals(data.get("title"))));
    }

    @Test
    void 고객이_주문하면_접수_알림이_알림함에_쌓이고_FCM을_보낸다() {
        registerFcmToken(CUSTOMER, "CUSTOMER", "placed-device");
        readAll(CUSTOMER, "CUSTOMER");

        assertThat(mvc.post().uri("/api/orders").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"storeId":1,"receiveType":"DELIVERY","address":"대구광역시 북구 복현로 100","latitude":35.8945,
                         "longitude":128.6205,"items":[{"productId":124,"quantity":2}]}"""))
                .hasStatus2xxSuccessful();
        long orderId = jdbc.queryForObject("SELECT MAX(id) FROM orders", Long.class);

        assertThat(jdbc.queryForList("SELECT CONCAT(user_id, ' ', type, ' ', title) FROM notification WHERE order_id = ?",
                String.class, orderId)).containsExactly(CUSTOMER + " STATUS_CHANGED 주문이 접수됐어요");
        verify(fcmSender, timeout(2000)).send("placed-device", Map.of(
                "type", "ORDER_STATUS_CHANGED", "orderId", String.valueOf(orderId),
                "title", "주문이 접수됐어요", "body", "쇼퍼를 찾고 있어요. 배정되면 알려 드릴게요.",
                "userId", String.valueOf(CUSTOMER), "unreadCount", "1"));
    }

    @Test
    void 쇼퍼가_주문을_수락하면_고객_알림함에_쌓이고_커밋_뒤_FCM을_보낸다() {
        jdbc.update("UPDATE users SET fcm_token = 'minji-device' WHERE id = 2");
        readAll(CUSTOMER, "CUSTOMER");
        long orderId = insertPlacedOrder();

        assertThat(mvc.post().uri("/api/shopper/orders/" + orderId + "/accept")
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk();

        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$[0].title").isEqualTo("쇼퍼가 배정됐어요");
                    json.assertThat().extractingPath("$[0].orderId").isEqualTo((int) orderId);
                    json.assertThat().extractingPath("$[0].read").isEqualTo(false);
                });
        verify(fcmSender, timeout(2000)).send("minji-device", Map.of(
                "type", "ORDER_STATUS_CHANGED", "orderId", String.valueOf(orderId),
                "title", "쇼퍼가 배정됐어요", "body", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요.",
                "userId", String.valueOf(CUSTOMER), "unreadCount", "1"));
    }

    @Test
    void 쇼퍼가_주문을_수락하면_수락한_쇼퍼에게도_맡은_장보기를_알린다() {
        jdbc.update("UPDATE users SET fcm_token = 'shopper-device' WHERE id = ?", SHOPPER);
        readAll(SHOPPER, "SHOPPER");
        long orderId = insertPlacedOrder();
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "VALUES (?, 124, '둘째 상품', 3, 1000)", orderId);
        String title = "주문 #" + orderId + " 장보기를 맡았어요";
        String body = "코스트코 대구점 · 테스트 상품 외 1개 · 나에게 배정됐어요";

        assertThat(mvc.post().uri("/api/shopper/orders/" + orderId + "/accept")
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk();

        // 알림함에도 남아 종 버튼에서 다시 볼 수 있다
        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$[0].title").isEqualTo(title);
                    json.assertThat().extractingPath("$[0].body").isEqualTo(body);
                    json.assertThat().extractingPath("$[0].orderId").isEqualTo((int) orderId);
                });
        verify(fcmSender, timeout(2000)).send("shopper-device", Map.of(
                "type", "ORDER_STATUS_CHANGED", "orderId", String.valueOf(orderId),
                "title", title, "body", body,
                "userId", String.valueOf(SHOPPER), "unreadCount", "1"));
    }

    @Test
    void 푸시의_안_읽은_알림_수는_받는_회원_것만_세고_모두_읽으면_다시_1부터_센다() {
        registerFcmToken(CUSTOMER, "CUSTOMER", "count-device");
        readAll(CUSTOMER, "CUSTOMER");
        insertNotification(SHOPPER, "남의 안 읽은 알림");

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "첫째 알림", "본문", null);
        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "둘째 알림", "본문", null);
        verifyUnreadCount("count-device", "첫째 알림", "1");
        verifyUnreadCount("count-device", "둘째 알림", "2");

        readAll(CUSTOMER, "CUSTOMER");
        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "읽은 뒤 알림", "본문", null);
        verifyUnreadCount("count-device", "읽은 뒤 알림", "1");
    }

    @Test
    void 고객이_주문하면_승인된_쇼퍼에게만_새_주문_FCM을_보내고_취소하면_목록_갱신_FCM을_보낸다() {
        jdbc.update("UPDATE users SET fcm_token = 'approved-device' WHERE id = ?", SHOPPER);
        jdbc.update("UPDATE users SET fcm_token = 'pending-device' WHERE id = 4");

        assertThat(mvc.post().uri("/api/orders").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"storeId":1,"receiveType":"DELIVERY","address":"대구광역시 북구 복현로 100","latitude":35.8945,
                         "longitude":128.6205,"items":[{"productId":124,"quantity":2}]}"""))
                .hasStatus2xxSuccessful();
        long orderId = jdbc.queryForObject("SELECT MAX(id) FROM orders", Long.class);

        verify(fcmSender, timeout(2000)).send(eq("approved-device"), argThat(data ->
                "새 주문이 들어왔어요".equals(data.get("title"))
                        && String.valueOf(orderId).equals(data.get("orderId"))
                        && String.valueOf(SHOPPER).equals(data.get("userId"))
                        // 알림함에 저장하지 않는 푸시라 안 읽은 알림 수가 없다
                        && !data.containsKey("unreadCount")
                        && data.get("body").contains("상품 1개")));

        assertThat(mvc.post().uri("/api/orders/" + orderId + "/cancel")
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")).hasStatusOk();
        // 제목이 없어 쇼퍼 앱은 알림을 띄우지 않고 목록만 다시 불러온다. 잠든 폰을 깨우지 않게 보통 우선순위로 보낸다
        verify(fcmSender, timeout(2000)).sendSilent("approved-device",
                Map.of("type", "ORDER_STATUS_CHANGED", "orderId", String.valueOf(orderId),
                        "userId", String.valueOf(SHOPPER)));
        verify(fcmSender, after(500).never()).send(eq("pending-device"), any());
        verify(fcmSender, never()).sendSilent(eq("pending-device"), any());
    }

    // ---- 죽은 토큰 ----

    @Test
    void FCM_이_죽은_토큰이라고_답하면_그_회원의_토큰을_지워_다음부터_보내지_않는다() {
        jdbc.update("UPDATE users SET fcm_token = 'dead-device' WHERE id = ?", CUSTOMER);
        doThrow(new FcmSendException(FcmSendException.Kind.TOKEN_GONE, "HTTP 404 UNREGISTERED"))
                .when(fcmSender).send(eq("dead-device"), any());

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "첫 알림", "본문", null);

        verify(fcmSender, timeout(2000)).send(eq("dead-device"), any());
        await(() -> fcmTokenOf(CUSTOMER) == null);
        // 알림함에는 그대로 쌓이고, 토큰이 없어 FCM 은 부르지 않는다
        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "다음 알림", "본문", null);
        verify(fcmSender, after(500).times(1)).send(eq("dead-device"), any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ? AND title = '다음 알림'",
                Integer.class, CUSTOMER)).isEqualTo(1);
    }

    @Test
    void 죽은_토큰이라는_답이_왔을_때_이미_새_토큰이_등록돼_있으면_지우지_않는다() {
        jdbc.update("UPDATE users SET fcm_token = 'old-device' WHERE id = ?", CUSTOMER);
        long handledBefore = dispatcher.stats().tokensRemovedCount();
        // FCM 이 답하기 전에 같은 회원이 새 폰에서 토큰을 등록했다
        doAnswer(invocation -> {
            registerFcmToken(CUSTOMER, "CUSTOMER", "new-device");
            throw new FcmSendException(FcmSendException.Kind.TOKEN_GONE, "HTTP 404 UNREGISTERED");
        }).when(fcmSender).send(eq("old-device"), any());

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "옛 폰으로 가던 알림", "본문", null);

        // 죽은 토큰 처리(지금도 그 토큰일 때만 지우기)가 끝날 때까지 기다린다
        await(() -> dispatcher.stats().tokensRemovedCount() > handledBefore);
        assertThat(fcmTokenOf(CUSTOMER)).isEqualTo("new-device");
    }

    @Test
    void 거절된_푸시는_다시_보내지_않고_토큰도_그대로_둔다() {
        jdbc.update("UPDATE users SET fcm_token = 'rejected-device' WHERE id = ?", CUSTOMER);
        doThrow(new FcmSendException(FcmSendException.Kind.REJECTED, "HTTP 400"))
                .when(fcmSender).send(eq("rejected-device"), any());

        notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "거절될 알림", "본문", null);

        verify(fcmSender, after(700).times(1)).send(eq("rejected-device"), any());
        assertThat(fcmTokenOf(CUSTOMER)).isEqualTo("rejected-device");
    }

    // ---- 토큰 등록 ----

    @Test
    void FCM_토큰에_빈칸이나_줄바꿈이나_한글이_있으면_등록하지_않는다() {
        jdbc.update("UPDATE users SET fcm_token = NULL WHERE id = ?", CUSTOMER);

        for (String token : List.of("has space", "line\\nbreak", "한글토큰", "tab\\ttoken", "zero\\u200Bwidth", "   ")) {
            assertThat(mvc.put().uri("/api/members/me/fcm-token")
                    .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                    .as(token).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        assertThat(fcmTokenOf(CUSTOMER)).isNull();

        // 보이는 ASCII 글자는 모두 받는다(실제 토큰의 형식은 FCM 문서에 없어 좁게 잡지 않았다)
        String token = "dQw4w9WgXcQ_abc-DEF:APA91bHexample_0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ.+/=~%";
        registerFcmToken(CUSTOMER, "CUSTOMER", token);
        assertThat(fcmTokenOf(CUSTOMER)).isEqualTo(token);
    }

    // ---- 보관 기간 ----

    @Test
    void 보관_기간_90일이_지난_알림만_오래된_것부터_나눠_지운다() {
        jdbc.update("DELETE FROM notification WHERE created_at < NOW() - INTERVAL 80 DAY");
        long oldest = insertNotificationCreatedDaysAgo(CUSTOMER, "가장 오래된 알림", 200);
        long older = insertNotificationCreatedDaysAgo(SHOPPER, "오래된 쇼퍼 알림", 120);
        long old = insertNotificationCreatedDaysAgo(CUSTOMER, "오래된 알림", 91);
        long recent = insertNotificationCreatedDaysAgo(CUSTOMER, "아직 남길 알림", 89);
        long fresh = insertNotification(CUSTOMER, "방금 온 알림");

        // 한 번에 2건까지만 지운다
        assertThat(notificationService.deleteExpired(2)).isEqualTo(2);
        assertThat(existingIds(oldest, older, old, recent, fresh)).containsExactly(old, recent, fresh);

        // 새벽 정리 작업은 남은 것을 모두 지운다
        cleanupScheduler.cleanUp();
        assertThat(existingIds(oldest, older, old, recent, fresh)).containsExactly(recent, fresh);
        assertThat(notificationService.deleteExpired(1000)).isZero();
    }

    @Test
    void 보관_기간_정리는_created_at_인덱스로_지울_알림을_찾는다() {
        assertThat(jdbc.queryForList("SHOW INDEX FROM notification WHERE Key_name = 'idx_notification_created'"))
                .hasSize(1).first().satisfies(index -> assertThat(index.get("Column_name")).isEqualTo("created_at"));
    }

    @Test
    void 트랜잭션이_롤백되면_FCM을_보내지_않는다() {
        jdbc.update("UPDATE users SET fcm_token = 'rollback-device' WHERE id = 2");

        tx.executeWithoutResult(status -> {
            notificationService.notify(CUSTOMER, NotificationType.STATUS_CHANGED, "롤백 알림", "보내지 않음", null);
            status.setRollbackOnly();
        });

        verify(fcmSender, after(500).never()).send(eq("rollback-device"), any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE title = '롤백 알림'", Integer.class))
                .isZero();
    }

    @Test
    void 내_알림을_지우면_204이고_알림함에서_빠진다() {
        long id = insertNotification(CUSTOMER, "지울 알림");

        assertThat(mvc.delete().uri("/api/notifications/" + id)
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().extractingPath("$[*].id").asArray().doesNotContain((int) id);
    }

    @Test
    void 남의_알림을_지우려_하면_404이고_주인의_알림함에_남는다() {
        long id = insertNotification(SHOPPER, "쇼퍼 알림");

        assertThat(mvc.delete().uri("/api/notifications/" + id)
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");

        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk().bodyJson().extractingPath("$[*].id").asArray().contains((int) id);
    }

    @Test
    void 모두_읽음으로_바꾸면_내_알림만_읽음이_되고_새_알림은_안_읽음이다() {
        long first = insertNotification(CUSTOMER, "읽을 알림 1");
        long second = insertNotification(CUSTOMER, "읽을 알림 2");
        long shopperOwn = insertNotification(SHOPPER, "쇼퍼 알림");

        assertThat(mvc.post().uri("/api/notifications/read-all")
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath(readOf(first)).asArray().containsExactly(true);
                    json.assertThat().extractingPath(readOf(second)).asArray().containsExactly(true);
                });
        // 남의 알림은 그대로 안 읽음이다
        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk().bodyJson().extractingPath(readOf(shopperOwn)).asArray().containsExactly(false);

        // 모두 읽음 뒤에 온 알림은 안 읽음이다
        long later = insertNotification(CUSTOMER, "나중 알림");
        assertThat(mvc.get().uri("/api/notifications").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().extractingPath(readOf(later)).asArray().containsExactly(false);

        // 여러 번 불러도 같은 결과다
        assertThat(mvc.post().uri("/api/notifications/read-all")
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    /** id 로 찾은 알림의 read 값. 다른 테스트가 쌓은 알림과 섞여 있어 위치로 찾지 않는다. */
    private static String readOf(long id) {
        return "$[?(@.id == " + id + ")].read";
    }

    private long insertNotification(long userId, String title) {
        return new SimpleJdbcInsert(jdbc).withTableName("notification")
                .usingColumns("user_id", "type", "title", "body")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("user_id", userId, "type", "STATUS_CHANGED", "title", title, "body", "테스트"))
                .longValue();
    }

    private long insertNotificationCreatedDaysAgo(long userId, String title, int days) {
        long id = insertNotification(userId, title);
        jdbc.update("UPDATE notification SET created_at = NOW() - INTERVAL ? DAY WHERE id = ?", days, id);
        return id;
    }

    /** ids 가운데 아직 남아 있는 알림. id 순. */
    private List<Long> existingIds(Long... ids) {
        return jdbc.queryForList("SELECT id FROM notification WHERE id IN ("
                + String.join(",", java.util.Collections.nCopies(ids.length, "?")) + ") ORDER BY id", Long.class, (Object[]) ids);
    }

    private String fcmTokenOf(long userId) {
        return jdbc.queryForObject("SELECT fcm_token FROM users WHERE id = ?", String.class, userId);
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

    private void verifyUnreadCount(String token, String title, String expected) {
        verify(fcmSender, timeout(2000)).send(eq(token),
                argThat(data -> title.equals(data.get("title")) && expected.equals(data.get("unreadCount"))));
    }

    private void readAll(long userId, String role) {
        assertThat(mvc.post().uri("/api/notifications/read-all")
                .header("X-User-Id", userId).header("X-User-Role", role))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private void registerFcmToken(long userId, String role, String token) {
        assertThat(mvc.put().uri("/api/members/me/fcm-token")
                .header("X-User-Id", userId).header("X-User-Role", role)
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private long insertPlacedOrder() {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", CUSTOMER);
        order.put("store_id", 1);
        order.put("status", "PLACED");
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 10000);
        order.put("fee", 1000);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 14500);
        long orderId = new SimpleJdbcInsert(jdbc).withTableName("orders")
                .usingColumns(order.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(order).longValue();
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "VALUES (?, 124, '테스트 상품', 1, 10000)", orderId);
        return orderId;
    }
}
