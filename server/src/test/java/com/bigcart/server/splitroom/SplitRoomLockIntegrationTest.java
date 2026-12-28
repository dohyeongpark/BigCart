package com.bigcart.server.splitroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.notification.fcm.FcmSender;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 자격이 없는 고객의 방 삭제·나가기·수량 수정이 방 행을 잠그지 않는지 확인한다 (실제 MySQL).
 * 다른 트랜잭션이 방 행을 잠근 동안 요청을 보낸다. 요청이 그 행을 잠그려 들면 잠금이 풀릴 때까지 답이 오지 않는다.
 * 시드: 고객 101~103. 상품 124 = 신라면 30개. 시계는 2026-12-22(화) 10시에 멈춰 있어 방은 12-26(토) 배송, 모집 중이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class SplitRoomLockIntegrationTest {

    static final long HOST = 101;
    static final long MINA = 102;
    static final long JUN = 103;
    static final long NO_ROOM = Long.MAX_VALUE;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    TestClock clock;

    @MockitoBean
    FcmSender fcmSender;

    @BeforeEach
    void stopClock() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    @Test
    void 방장도_참여자도_아닌_고객의_요청은_방_행이_잠겨_있어도_기다리지_않고_거절된다() throws Exception {
        long roomId = newRoom();
        join(HOST, roomId, 2);
        join(MINA, roomId, 3);

        whileLocked(roomId, () -> {
            // 준은 방장도 참여자도 아니다. 미나는 참여자지만 방장이 아니다.
            assertWithoutWaiting("남의 방 삭제", () -> deleteRoom(JUN, roomId), HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "방장만 방을 지울 수 있어요.");
            assertWithoutWaiting("참여자의 방 삭제", () -> deleteRoom(MINA, roomId), HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "방장만 방을 지울 수 있어요.");
            assertWithoutWaiting("참여하지 않은 방 나가기", () -> leave(JUN, roomId), HttpStatus.NOT_FOUND, "NOT_FOUND",
                    "참여하지 않은 방이에요.");
            assertWithoutWaiting("참여하지 않은 방 수량 수정", () -> changeQuantity(JUN, roomId, 1),
                    HttpStatus.NOT_FOUND, "NOT_FOUND", "참여하지 않은 방이에요.");
        });

        assertThat(roomStatus(roomId)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("SELECT SUM(oi.quantity) FROM order_item oi JOIN orders o ON o.id = oi.order_id "
                + "WHERE o.split_room_id = ? AND o.status = 'PLACED'", Integer.class, roomId)).isEqualTo(5);
    }

    @Test
    void 없는_방은_404이고_모집이_끝난_방은_참여하지_않았어도_SPLIT_ROOM_CLOSED_다() throws Exception {
        for (Supplier<MvcTestResult> request : List.<Supplier<MvcTestResult>>of(
                () -> deleteRoom(JUN, NO_ROOM), () -> leave(JUN, NO_ROOM), () -> changeQuantity(JUN, NO_ROOM, 1))) {
            assertThat(request.get()).hasStatus(HttpStatus.NOT_FOUND).bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.code").isEqualTo("NOT_FOUND");
                json.assertThat().extractingPath("$.message").isEqualTo("방을 찾을 수 없어요.");
            });
        }

        // 방장이 지운 방: 확인 순서는 모집 중인지가 참여했는지보다 먼저다. 방장이 아니면 삭제는 여전히 403 이다.
        long roomId = newRoom();
        assertThat(deleteRoom(HOST, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        whileLocked(roomId, () -> {
            assertWithoutWaiting("닫힌 방 나가기", () -> leave(JUN, roomId), HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED", null);
            assertWithoutWaiting("닫힌 방 수량 수정", () -> changeQuantity(JUN, roomId, 1),
                    HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED", null);
            assertWithoutWaiting("닫힌 남의 방 삭제", () -> deleteRoom(JUN, roomId), HttpStatus.FORBIDDEN, "FORBIDDEN", null);
        });
    }

    @Test
    void 참여자와_방장의_요청은_방_행이_풀릴_때까지_기다렸다가_그대로_처리된다() throws Exception {
        long roomId = newRoom();
        join(HOST, roomId, 2);
        join(MINA, roomId, 3);
        join(JUN, roomId, 4);

        List<CompletableFuture<MvcTestResult>> sent = new ArrayList<>();
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.executeQuery("SELECT id FROM split_room WHERE id = " + roomId + " FOR UPDATE");
                sent.add(CompletableFuture.supplyAsync(() -> changeQuantity(MINA, roomId, 5)));
                sent.add(CompletableFuture.supplyAsync(() -> leave(JUN, roomId)));
                // 자격이 있는 요청은 전처럼 방을 잠그려고 기다린다
                assertThatThrownBy(() -> CompletableFuture.anyOf(sent.get(0), sent.get(1)).get(2, TimeUnit.SECONDS))
                        .isInstanceOf(TimeoutException.class);
            } finally {
                holder.rollback();
            }
        }
        assertThat(sent.get(0).get(10, TimeUnit.SECONDS)).hasStatusOk()
                .bodyJson().extractingPath("$.products[0].myQuantity").isEqualTo(5);
        assertThat(sent.get(1).get(10, TimeUnit.SECONDS)).hasStatus(HttpStatus.NO_CONTENT);

        // 방장: 다른 참여자가 있으면 못 지우고, 모두 나가면 지운다(잠근 뒤의 값으로 판단)
        assertThat(deleteRoom(HOST, roomId)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("SPLIT_ROOM_HAS_MEMBERS");
        assertThat(leave(MINA, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(deleteRoom(HOST, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(roomStatus(roomId)).isEqualTo("CANCELED");
    }

    @Test
    void 잠금을_기다린_수량_수정은_잠그기_전에_읽은_값이_아니라_기다린_뒤의_수량으로_판단한다() throws Exception {
        // 30개 중 25개가 모였다. 미나와 준이 4개씩 더 담으면 33개라 한 명만 된다.
        long roomId = newRoom();
        join(HOST, roomId, 10);
        join(MINA, roomId, 10);
        join(JUN, roomId, 5);

        List<CompletableFuture<MvcTestResult>> sent = new ArrayList<>();
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.executeQuery("SELECT id FROM split_room WHERE id = " + roomId + " FOR UPDATE");
                // 둘 다 잠그기 전 확인을 지나 방 잠금을 기다린다. 이때 읽은 남은 수량은 둘 다 5개다.
                sent.add(CompletableFuture.supplyAsync(() -> changeQuantity(MINA, roomId, 14)));
                sent.add(CompletableFuture.supplyAsync(() -> changeQuantity(JUN, roomId, 9)));
                assertThatThrownBy(() -> CompletableFuture.anyOf(sent.get(0), sent.get(1)).get(2, TimeUnit.SECONDS))
                        .isInstanceOf(TimeoutException.class);
            } finally {
                holder.rollback();
            }
        }
        List<Integer> statuses = new ArrayList<>();
        for (CompletableFuture<MvcTestResult> result : sent) {
            statuses.add(result.get(10, TimeUnit.SECONDS).getResponse().getStatus());
        }

        assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK.value(), HttpStatus.CONFLICT.value());
        assertThat(jdbc.queryForObject("SELECT SUM(oi.quantity) FROM order_item oi JOIN orders o ON o.id = oi.order_id "
                + "WHERE o.split_room_id = ? AND o.status = 'PLACED'", Integer.class, roomId)).isEqualTo(29);
    }

    /** 잠금을 기다리는 요청은 여기서 시간 초과로 실패한다(MySQL 의 잠금 대기 기본값은 50초). message 가 null 이면 문구는 보지 않는다. */
    private static void assertWithoutWaiting(String what, Supplier<MvcTestResult> request,
                                             HttpStatus status, String code, String message) {
        CompletableFuture<MvcTestResult> sent = CompletableFuture.supplyAsync(request);
        MvcTestResult result;
        try {
            result = sent.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(what + " 요청이 10초 안에 끝나지 않았다. 자격이 없는데 방의 잠금을 기다린다", e);
        }
        assertThat(result).as(what).hasStatus(status).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo(code);
            if (message != null) {
                json.assertThat().extractingPath("$.message").isEqualTo(message);
            }
        });
    }

    /** 다른 트랜잭션(예: 다른 고객의 참여, 쇼퍼의 동작)이 방 행을 잠그고 있는 동안 body 를 실행한다. */
    private void whileLocked(long roomId, Runnable body) throws Exception {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.executeQuery("SELECT id FROM split_room WHERE id = " + roomId + " FOR UPDATE");
                body.run();
            } finally {
                holder.rollback();
            }
        }
    }

    private String roomStatus(long roomId) {
        return jdbc.queryForObject("SELECT status FROM split_room WHERE id = ?", String.class, roomId);
    }

    /** 방장 101 이 신라면 한 묶음을 나누는 방을 만든다. */
    private long newRoom() {
        MvcTestResult created = send(HttpMethod.POST, HOST, "/api/split-rooms",
                "{\"title\":\"라면 나눠요\",\"storeId\":1,\"productIds\":[124]}");
        assertThat(created).hasStatusOk();
        String body = new String(created.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JsonPath.<Number>read(body, "$.id").longValue();
    }

    private void join(long userId, long roomId, int quantity) {
        assertThat(send(HttpMethod.POST, userId, "/api/split-rooms/" + roomId + "/orders",
                "{\"items\":[{\"productId\":124,\"quantity\":" + quantity + "}],\"address\":\"대구광역시 북구 복현로 100\","
                        + "\"latitude\":35.8945,\"longitude\":128.6205}")).hasStatusOk();
    }

    private MvcTestResult deleteRoom(long userId, long roomId) {
        return send(HttpMethod.DELETE, userId, "/api/split-rooms/" + roomId, null);
    }

    private MvcTestResult changeQuantity(long userId, long roomId, int quantity) {
        return send(HttpMethod.PATCH, userId, "/api/split-rooms/" + roomId + "/orders/me",
                "{\"items\":[{\"productId\":124,\"quantity\":" + quantity + "}]}");
    }

    private MvcTestResult leave(long userId, long roomId) {
        return send(HttpMethod.DELETE, userId, "/api/split-rooms/" + roomId + "/orders/me", null);
    }

    private MvcTestResult send(HttpMethod method, long userId, String uri, String body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(method).uri(uri)
                .header("X-User-Id", userId).header("X-User-Role", "CUSTOMER");
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
