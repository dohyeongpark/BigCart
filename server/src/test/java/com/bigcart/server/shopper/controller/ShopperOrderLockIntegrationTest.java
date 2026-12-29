package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 담당이 아닌 쇼퍼의 요청이 남의 주문 행과 소분 방 행을 잠그지 않는지 확인한다 (실제 MySQL).
 * 다른 트랜잭션이 행을 잠근 동안 요청을 보낸다. 요청이 그 행을 잠그려 들면 잠금이 풀릴 때까지 답이 오지 않는다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2, 승인 쇼퍼 3, 승인 대기 쇼퍼 4.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ShopperOrderLockIntegrationTest {

    static final long SHOPPER = 3;
    static final long PENDING_SHOPPER = 4;
    static final String AT_STORE = "{\"latitude\":35.9063700,\"longitude\":128.6180920}";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        String uploadDir = Files.createTempDirectory("bigcart-uploads").toString();
        registry.add("bigcart.upload-dir", () -> uploadDir);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void 담당이_아닌_쇼퍼의_요청은_주문_행이_잠겨_있어도_기다리지_않고_403이다() throws Exception {
        long orderId = insertOrder(null, "SHOPPING", insertApprovedShopper());
        long itemId = itemId(orderId);

        whileLocked(List.of("SELECT id FROM orders WHERE id = " + orderId + " FOR UPDATE"), () -> {
            // 승인 전 쇼퍼도 역할은 쇼퍼라 같은 길로 들어온다
            for (long shopper : List.of(SHOPPER, PENDING_SHOPPER)) {
                actions(shopper, orderId, itemId).forEach(ShopperOrderLockIntegrationTest::assertForbiddenWithoutWaiting);
            }
        });

        assertThat(jdbc.queryForMap("SELECT status, receipt_match_count FROM orders WHERE id = ?", orderId))
                .containsEntry("status", "SHOPPING").containsEntry("receipt_match_count", null);
        assertThat(jdbc.queryForObject("SELECT status FROM order_item WHERE id = ?", String.class, itemId))
                .isEqualTo("PENDING");
    }

    @Test
    void 담당이_아닌_쇼퍼의_요청은_소분_방과_방의_주문이_잠겨_있어도_기다리지_않고_403이다() throws Exception {
        long owner = insertApprovedShopper();
        long room = insertRoom();
        long first = insertOrder(room, "SHOPPING", owner);
        long second = insertOrder(room, "SHOPPING", owner);
        long itemId = itemId(first);

        // 방 → 주문 순서는 쇼퍼 동작이 잠그는 순서와 같다
        whileLocked(List.of("SELECT id FROM split_room WHERE id = " + room + " FOR UPDATE",
                "SELECT id FROM orders WHERE split_room_id = " + room + " FOR UPDATE"), () -> {
            for (long orderId : List.of(first, second)) {
                actions(SHOPPER, orderId, itemId).forEach(ShopperOrderLockIntegrationTest::assertForbiddenWithoutWaiting);
            }
        });

        assertThat(jdbc.queryForList("SELECT status FROM orders WHERE split_room_id = ?", String.class, room))
                .containsExactly("SHOPPING", "SHOPPING");
        assertThat(jdbc.queryForList("SELECT oi.status FROM order_item oi JOIN orders o ON o.id = oi.order_id "
                + "WHERE o.split_room_id = ?", String.class, room)).containsExactly("PENDING", "PENDING");
    }

    @Test
    void 없는_주문은_404이고_담당_쇼퍼는_잠금이_없으면_그대로_처리한다() {
        long orderId = insertOrder(null, "SHOPPING", SHOPPER);

        actions(SHOPPER, Long.MAX_VALUE, itemId(orderId)).forEach((action, request) ->
                assertThat(request.get()).as(action).hasStatus(HttpStatus.NOT_FOUND)
                        .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND"));

        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + itemId(orderId) + "/pick"))
                .hasStatusOk().bodyJson().extractingPath("$.items[0].status").isEqualTo("PICKED");
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/pay"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PAID");
    }

    /** 담당 쇼퍼만 할 수 있는 동작 전부. 수락은 담당이 정해지기 전이라 뺀다. */
    private Map<String, Supplier<MvcTestResult>> actions(long shopperId, long orderId, long itemId) {
        String order = "/api/shopper/orders/" + orderId;
        Map<String, Supplier<MvcTestResult>> actions = new LinkedHashMap<>();
        actions.put("arrive", () -> postJson(shopperId, order + "/arrive", AT_STORE));
        actions.put("pick", () -> post(shopperId, order + "/items/" + itemId + "/pick"));
        actions.put("sold-out", () -> post(shopperId, order + "/items/" + itemId + "/sold-out"));
        actions.put("receipt", () -> postJson(shopperId, order + "/receipt", "{\"matchedCount\":1}"));
        actions.put("pay", () -> post(shopperId, order + "/pay"));
        actions.put("depart", () -> post(shopperId, order + "/depart"));
        actions.put("door-delivered", () -> mvc.post().uri(order + "/door-delivered").multipart()
                .file(new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()))
                .header("X-User-Id", shopperId).header("X-User-Role", "SHOPPER").exchange());
        return actions;
    }

    /** 잠금을 기다리는 요청은 여기서 시간 초과로 실패한다(MySQL 의 잠금 대기 기본값은 50초). */
    private static void assertForbiddenWithoutWaiting(String action, Supplier<MvcTestResult> request) {
        CompletableFuture<MvcTestResult> sent = CompletableFuture.supplyAsync(request);
        try {
            assertThat(sent.get(10, TimeUnit.SECONDS)).as(action)
                    .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        } catch (Exception e) {
            throw new AssertionError(action + " 요청이 10초 안에 끝나지 않았다. 담당이 아닌데 잠금을 기다린다", e);
        }
    }

    /** 다른 트랜잭션(예: 담당 쇼퍼의 동작)이 행을 잠그고 있는 동안 body 를 실행한다. */
    private void whileLocked(List<String> lockQueries, Runnable body) throws Exception {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                for (String query : lockQueries) {
                    lock.executeQuery(query);
                }
                body.run();
            } finally {
                holder.rollback();
            }
        }
    }

    private MvcTestResult post(long userId, String uri) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult postJson(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    /** 다 찬 방. 신라면(상품 124) 한 묶음을 나눈다. */
    private long insertRoom() {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", 2, "title", "라면 한 봉지도 좋아요",
                "status", "FULL", "delivery_date", "2026-12-26", "closes_at", "2026-12-26 00:00:00"));
        jdbc.update("INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price) "
                + "SELECT ?, id, price, share_unit_count, CEIL(price / share_unit_count / 100) * 100 "
                + "FROM product WHERE id = 124", roomId);
        return roomId;
    }

    /** 고객 2 가 신라면 하나를 주문했다. roomId 가 null 이면 일반 주문이다. */
    private long insertOrder(Long roomId, String status, long shopperId) {
        int itemAmount = roomId == null ? 24990 : 900;
        int fee = itemAmount / 10;
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        // 소분 주문은 방의 배송일을 따른다(ck_orders_delivery)
        order.put("delivery_date", roomId == null ? null : "2026-12-26");
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", itemAmount);
        order.put("fee", fee);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", itemAmount + fee + 3500);
        long orderId = insert("orders", order);
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "VALUES (?, 124, '신라면', 1, ?)", orderId, itemAmount);
        return orderId;
    }

    private long insertApprovedShopper() {
        long id = insert("users", Map.of("email", "lock-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", "테스트쇼퍼", "phone", "010-0000-9999", "role", "SHOPPER"));
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status) VALUES (?, '/x.jpg', 'APPROVED')", id);
        return id;
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }

    private long itemId(long orderId) {
        return jdbc.queryForObject("SELECT id FROM order_item WHERE order_id = ?", Long.class, orderId);
    }
}
