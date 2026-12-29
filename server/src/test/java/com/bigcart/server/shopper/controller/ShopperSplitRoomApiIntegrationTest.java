package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.notification.fcm.FcmSender;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 쇼퍼가 소분 방의 주문을 한꺼번에 처리하는 흐름의 통합 테스트 (실제 MySQL).
 * 방은 신라면(상품 124, 24,990원, 30개, 개당 900원)이고 배송일은 2026-12-26(토)이다. 쇼퍼 3 은 승인, 4 는 승인 대기.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class ShopperSplitRoomApiIntegrationTest {

    static final long SHOPPER = 3;
    static final long PENDING_SHOPPER = 4;
    static final long PRODUCT = 124;
    static final long TUNA = 134;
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
    TestClock clock;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MySQLContainer mysql;

    @MockitoBean
    FcmSender fcmSender;

    /** 모집 마감 전으로 멈춘다. 1분마다 도는 자동 취소가 테스트의 방을 건드리지 않는다. */
    @BeforeEach
    void stopClock() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    @Test
    void 모집_중인_방의_주문은_새_주문_목록에_없고_열거나_수락할_수_없다() {
        long room = insertRoom("OPEN");
        List<Long> orders = insertOrders(room, 10, 8);

        assertThat(get(SHOPPER, "/api/shopper/orders/available"))
                .hasStatusOk().bodyJson().extractingPath("$[*].id").asArray()
                .doesNotContainAnyElementsOf(ints(orders));
        for (long orderId : orders) {
            assertError(get(SHOPPER, order(orderId)), HttpStatus.FORBIDDEN, "FORBIDDEN");
            assertError(post(SHOPPER, order(orderId) + "/accept"), HttpStatus.CONFLICT, "INVALID_STATUS");
        }
        assertThat(statuses(orders)).containsOnly("PLACED");
    }

    @Test
    void 다_찬_방은_목록에_한_건만_나오고_방의_주문을_모두_보여_준다() {
        long room = insertRoom("FULL");
        long left = insertOrder(room, 5);
        jdbc.update("UPDATE orders SET status = 'CANCELED', cancel_reason = 'ROOM_LEFT' WHERE id = ?", left);
        long first = insertOrder(room, 18);
        long second = insertOrder(room, 12);
        jdbc.update("UPDATE users SET nickname = '라면왕' WHERE id = (SELECT customer_id FROM orders WHERE id = ?)", second);
        long otherRoom = insertRoom("FULL");
        List<Long> otherOrders = insertOrders(otherRoom, 30);
        long normal = insertOrder(null, 1);

        assertThat(get(SHOPPER, "/api/shopper/orders/available")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[?(@.id in [" + left + "," + first + "," + second + "])].id")
                    .asArray().containsExactly((int) first);
            String row = "$[?(@.id == " + first + ")]";
            json.assertThat().extractingPath(row + ".deliveryDate").asArray().containsExactly("2026-12-26");
            json.assertThat().extractingPath(row + ".deliveryTime").asArray().containsExactly((Object) null);
            json.assertThat().extractingPath(row + ".splitRoom").asArray().containsExactly(Map.of(
                    "roomId", (int) room, "title", "라면 한 봉지도 좋아요", "status", "PLACED",
                    "products", List.of(Map.of("productId", 124, "productName", "농심 신라면 120g x 30개",
                            "bundlePrice", 24990, "bundleCount", 30)),
                    "orders", List.of(
                            stopBeforeAccept(first, "김○○", 18),
                            stopBeforeAccept(second, "라면왕", 12))));
            json.assertThat().extractingPath("$[?(@.id == " + otherOrders.getFirst() + ")].splitRoom.orders[*].orderId")
                    .asArray().containsExactlyElementsOf(ints(otherOrders));
            String normalRow = "$[?(@.id == " + normal + ")]";
            json.assertThat().extractingPath(normalRow + ".deliveryTime").asArray().containsExactly("16:00");
            json.assertThat().extractingPath(normalRow + ".splitRoom").asArray().containsExactly((Object) null);
        });

        // 목록에 없는 주문도 승인된 쇼퍼는 열 수 있다. 연락처와 상세 주소는 일반 주문처럼 수락한 뒤에 보인다
        assertThat(get(SHOPPER, order(second))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.customerPhone").isNull();
            json.assertThat().extractingPath("$.address").isEqualTo("대구광역시 북구 복현로");
            json.assertThat().extractingPath("$.deliveryDate").isEqualTo("2026-12-26");
            json.assertThat().extractingPath("$.deliveryTime").isNull();
            json.assertThat().extractingPath("$.splitRoom.orders[*].orderId")
                    .asArray().containsExactly((int) first, (int) second);
        });
        assertError(get(PENDING_SHOPPER, order(second)), HttpStatus.FORBIDDEN, "MEMBERSHIP_NOT_APPROVED");

        // 나간 사람의 주문은 id 를 알아도 열거나 수락할 수 없고, 수락을 시도해도 방의 다른 주문은 그대로다
        assertError(get(SHOPPER, order(left)), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertError(post(SHOPPER, order(left) + "/accept"), HttpStatus.CONFLICT, "INVALID_STATUS");
        assertThat(statuses(List.of(left, first, second))).containsExactly("CANCELED", "PLACED", "PLACED");
    }

    /** 좌표는 앱의 SplitDeliveryTest 와 같다. 주문한 순서와 매장에서 가까운 순서가 다르다. */
    @Test
    void 배송지는_매장에서_가까운_순으로_오고_전체_주소와_거리는_수락한_뒤에_보인다() {
        long room = insertRoom("FULL");
        long middle = insertOrder(room, 12);
        long near = insertOrder(room, 10);
        long far = insertOrder(room, 8);
        moveTo(middle, "대구광역시 북구 침산로 1 101동", "35.8890", "128.5880");
        moveTo(near, "대구광역시 북구 대현로 24 302호", "35.9000", "128.6100");
        moveTo(far, "대구광역시 중구 동인로 3 805호", "35.8690", "128.6060");
        String stops = "$[?(@.id == " + middle + ")].splitRoom.orders[*]";

        assertThat(get(SHOPPER, "/api/shopper/orders/available")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath(stops + ".address").asArray()
                    .containsExactly("대구광역시 북구 대현로", "대구광역시 북구 침산로", "대구광역시 중구 동인로");
            json.assertThat().extractingPath(stops + ".distanceFromStoreM").asArray().containsExactly(null, null, null);
        });

        assertThat(post(SHOPPER, order(middle) + "/accept")).hasStatusOk();
        assertThat(get(SHOPPER, "/api/shopper/orders")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath(stops + ".orderId").asArray()
                    .containsExactly((int) near, (int) middle, (int) far);
            json.assertThat().extractingPath(stops + ".distanceFromStoreM").asArray().containsExactly(1016, 3328, 4296);
            json.assertThat().extractingPath(stops + ".address").asArray().containsExactly(
                    "대구광역시 북구 대현로 24 302호", "대구광역시 북구 침산로 1 101동", "대구광역시 중구 동인로 3 805호");
        });
    }

    @Test
    void 수락부터_배송_출발까지는_방_전체를_문_앞_완료는_주문마다_처리한다() {
        long room = insertRoom("FULL");
        List<Long> orders = insertOrders(room, 10, 8, 12);
        long opened = orders.get(1);
        int orderCountBefore = totalOrderCount();

        assertThat(post(SHOPPER, order(opened) + "/accept")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.id").isEqualTo((int) opened);
            json.assertThat().extractingPath("$.splitRoom.orders[*].status").asArray()
                    .containsExactly("ASSIGNED", "ASSIGNED", "ASSIGNED");
        });
        assertThat(get(SHOPPER, "/api/shopper/orders/available"))
                .hasStatusOk().bodyJson().extractingPath("$[*].id").asArray()
                .doesNotContainAnyElementsOf(ints(orders));
        // 방의 주문이 셋이어도 쇼퍼에게는 연 주문으로 한 번만 알린다
        assertThat(jdbc.queryForList("SELECT CONCAT(n.order_id, ' ', n.title, ' / ', n.body) FROM notification n "
                + "JOIN orders o ON o.id = n.order_id WHERE o.split_room_id = ? AND n.user_id = ?",
                String.class, room, SHOPPER)).containsExactly(opened + " 소분 구매 장보기를 맡았어요 / "
                + "코스트코 대구점 · 농심 신라면 120g x 30개 · 배송지 3곳 · 나에게 배정됐어요");
        assertThat(get(SHOPPER, "/api/shopper/orders"))
                .hasStatusOk().bodyJson().extractingPath("$[?(@.splitRoom.roomId == " + room + ")].id").asArray()
                .containsExactlyInAnyOrderElementsOf(ints(orders));

        assertThat(postJson(SHOPPER, order(opened) + "/arrive", AT_STORE)).hasStatusOk();
        assertThat(statuses(orders)).containsOnly("SHOPPING");

        assertError(post(SHOPPER, order(opened) + "/pay"), HttpStatus.CONFLICT, "ITEMS_PENDING");
        // 다른 방의 품목은 고를 수 없고, 실패하면 방의 어느 품목도 바뀌지 않는다
        long otherRoomOrder = insertOrder(insertRoom("FULL"), 30);
        assertError(post(SHOPPER, order(opened) + "/items/" + itemId(otherRoomOrder) + "/pick"),
                HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertThat(itemStatuses(orders)).containsOnly("PENDING");
        // 쇼퍼에게는 한 사람의 몫이 아니라 살 묶음을 보여 준다
        assertThat(post(SHOPPER, order(opened) + "/items/" + shopItemId(opened, PRODUCT) + "/pick"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.items[*].quantity").asArray().containsExactly(1);
                    json.assertThat().extractingPath("$.items[*].price").asArray().containsExactly(24990);
                    json.assertThat().extractingPath("$.itemsAmount").isEqualTo(24990);
                });
        assertThat(itemStatuses(orders)).containsOnly("PICKED");

        assertThat(postJson(SHOPPER, order(opened) + "/receipt", "{\"matchedCount\":1,\"recognizedTotal\":24990}"))
                .hasStatusOk();
        assertThat(jdbc.queryForList("SELECT id FROM orders WHERE split_room_id = ? AND receipt_total IS NOT NULL",
                Long.class, room)).containsExactly(opened);

        // 수락한 주문이 아닌 다른 주문에서 눌러도 방 전체가 결제된다
        assertThat(post(SHOPPER, order(orders.getLast()) + "/pay")).hasStatusOk();
        assertThat(statuses(orders)).containsOnly("PAID");
        assertThat(jdbc.queryForList("SELECT final_amount FROM orders WHERE split_room_id = ? ORDER BY id",
                Integer.class, room)).containsExactly(13400, 11500, 15400);

        assertThat(post(SHOPPER, order(opened) + "/depart")).hasStatusOk()
                .bodyJson().extractingPath("$.splitRoom.status").isEqualTo("DELIVERING");
        assertThat(statuses(orders)).containsOnly("DELIVERING");
        assertThat(doorDelivered(opened)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.splitRoom.orders[*].status").asArray()
                    .containsExactly("DELIVERING", "COMPLETED", "DELIVERING");
            json.assertThat().extractingPath("$.splitRoom.status").isEqualTo("DELIVERING");
        });
        // 이미 출발한 방은 어느 주문으로도 다시 출발할 수 없다
        assertError(post(SHOPPER, order(orders.getFirst()) + "/depart"), HttpStatus.CONFLICT, "INVALID_STATUS");
        assertThat(doorDelivered(orders.getFirst())).hasStatusOk();
        assertThat(doorDelivered(orders.getLast())).hasStatusOk()
                .bodyJson().extractingPath("$.splitRoom.status").isEqualTo("COMPLETED");

        for (long orderId : orders) {
            assertThat(jdbc.queryForList("SELECT status FROM order_status_history WHERE order_id = ? ORDER BY id",
                    String.class, orderId)).containsExactly("ASSIGNED", "SHOPPING", "PAID", "DELIVERING", "COMPLETED");
            assertThat(notificationTypes(orderId)).hasSize(5).containsOnly("STATUS_CHANGED");
            assertThat(jdbc.queryForObject("SELECT u.stamp_count FROM users u JOIN orders o ON o.customer_id = u.id "
                    + "WHERE o.id = ?", Integer.class, orderId)).isEqualTo(1);
        }
        assertThat(totalOrderCount()).isEqualTo(orderCountBefore);
        assertThat(roomStatus(room)).isEqualTo("FULL");
    }

    @RepeatedTest(5)
    void 두_쇼퍼가_같은_방의_서로_다른_주문을_동시에_수락하면_한_명이_전부_맡는다() throws Exception {
        List<Long> orders = insertOrders(insertRoom("FULL"), 10, 8, 12);
        List<Long> shoppers = List.of(SHOPPER, insertApprovedShopper());
        List<Long> targets = List.of(orders.getFirst(), orders.getLast());

        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcTestResult>> calls = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                long shopper = shoppers.get(i);
                String uri = order(targets.get(i)) + "/accept";
                calls.add(pool.submit(() -> {
                    start.await();
                    return post(shopper, uri);
                }));
            }
            start.countDown();
        }
        int winner = calls.getFirst().get().getResponse().getStatus() == 200 ? 0 : 1;
        int loser = 1 - winner;

        assertThat(calls.get(winner).get()).hasStatusOk();
        assertError(calls.get(loser).get(), HttpStatus.CONFLICT, "ORDER_ALREADY_ASSIGNED");
        assertThat(jdbc.queryForList("SELECT shopper_id FROM orders WHERE id IN (?, ?, ?)",
                Long.class, orders.toArray())).hasSize(3).containsOnly(shoppers.get(winner));
        for (long orderId : orders) {
            assertThat(notificationTypes(orderId)).containsExactly("STATUS_CHANGED");
        }
        // 못 맡은 쇼퍼는 자기가 고른 주문도 처리할 수 없다
        assertError(postJson(shoppers.get(loser), order(targets.get(loser)) + "/arrive", AT_STORE),
                HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void 같은_고객의_주문_두_건을_두_쇼퍼가_동시에_문_앞_완료해도_둘_다_끝나고_스탬프가_2개다() throws Exception {
        long otherShopper = insertApprovedShopper();
        long first = insertOrder(insertRoom("FULL"), 30);
        long second = insertOrder(insertRoom("FULL"), 30);
        long customer = jdbc.queryForObject("SELECT customer_id FROM orders WHERE id = ?", Long.class, first);
        jdbc.update("UPDATE orders SET status = 'DELIVERING', shopper_id = ? WHERE id = ?", SHOPPER, first);
        jdbc.update("UPDATE orders SET status = 'DELIVERING', shopper_id = ?, customer_id = ? WHERE id = ?",
                otherShopper, customer, second);

        List<MvcTestResult> results = sendWhileLocked("users", customer,
                () -> doorDelivered(SHOPPER, first), () -> doorDelivered(otherShopper, second));

        assertThat(results).allSatisfy(result -> assertThat(result).hasStatusOk());
        assertThat(jdbc.queryForObject("SELECT stamp_count FROM users WHERE id = ?", Integer.class, customer))
                .isEqualTo(2);
    }

    @Test
    void 고객의_일반_주문이_배달_완료되는_순간에_같은_상품의_방에_참여해도_둘_다_된다() throws Exception {
        long normal = insertOrder(null, 1);
        jdbc.update("UPDATE orders SET status = 'DELIVERING', shopper_id = ? WHERE id = ?", SHOPPER, normal);
        jdbc.update("UPDATE order_item SET status = 'PICKED' WHERE order_id = ?", normal);
        long customer = jdbc.queryForObject("SELECT customer_id FROM orders WHERE id = ?", Long.class, normal);
        long room = insertRoom("OPEN");

        List<MvcTestResult> results = sendWhileLocked("product", PRODUCT,
                () -> doorDelivered(SHOPPER, normal), () -> join(customer, room));

        assertThat(results).allSatisfy(result -> assertThat(result).hasStatusOk());
    }

    @Test
    void 일반_주문의_두_품목을_동시에_품절_처리해도_둘_다_환불액에_들어간다() throws Exception {
        long normal = insertOrder(null, 1);
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "VALUES (?, 134, '참치', 1, 2400), (?, 354, '스팸', 1, 5000)", normal, normal);
        jdbc.update("UPDATE orders SET status = 'SHOPPING', shopper_id = ?, item_amount = 8300, fee = 900, "
                + "approved_amount = 12700 WHERE id = ?", SHOPPER, normal);
        List<Long> items = jdbc.queryForList(
                "SELECT id FROM order_item WHERE order_id = ? ORDER BY id", Long.class, normal);

        List<MvcTestResult> results = sendWhileLocked("orders", normal,
                () -> post(SHOPPER, order(normal) + "/items/" + items.get(0) + "/sold-out"),
                () -> post(SHOPPER, order(normal) + "/items/" + items.get(1) + "/sold-out"));

        assertThat(results).allSatisfy(result -> assertThat(result).hasStatusOk());
        assertThat(jdbc.queryForObject("SELECT refund_amount FROM orders WHERE id = ?", Integer.class, normal))
                .isEqualTo(900 + 2400);
    }

    @Test
    void 하나뿐인_상품이_품절이면_방의_주문을_모두_취소하고_전액_환불하고_방을_닫는다() {
        long room = insertRoom("FULL");
        List<Long> orders = insertOrders(room, 10, 8, 12);
        long opened = orders.get(1);
        assertThat(post(SHOPPER, order(opened) + "/accept")).hasStatusOk();
        assertThat(postJson(SHOPPER, order(opened) + "/arrive", AT_STORE)).hasStatusOk();

        // 쇼퍼가 맡은 뒤 품절로 취소된 주문은 방에 그대로 보인다
        assertThat(post(SHOPPER, order(opened) + "/items/" + shopItemId(opened, PRODUCT) + "/sold-out"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("CANCELED");
                    json.assertThat().extractingPath("$.splitRoom.orders[*].orderId")
                            .asArray().containsExactlyElementsOf(ints(orders));
                    json.assertThat().extractingPath("$.splitRoom.orders[*].status")
                            .asArray().containsExactly("CANCELED", "CANCELED", "CANCELED");
                });

        assertThat(jdbc.queryForList("SELECT cancel_reason, refund_amount, final_amount FROM orders "
                + "WHERE split_room_id = ? ORDER BY id", room)).containsExactly(
                Map.of("cancel_reason", "ALL_SOLD_OUT", "refund_amount", 13400, "final_amount", 0),
                Map.of("cancel_reason", "ALL_SOLD_OUT", "refund_amount", 11500, "final_amount", 0),
                Map.of("cancel_reason", "ALL_SOLD_OUT", "refund_amount", 15400, "final_amount", 0));
        assertThat(roomStatus(room)).isEqualTo("CANCELED");
        for (long orderId : orders) {
            assertThat(jdbc.queryForList("SELECT changed_by FROM order_status_history "
                    + "WHERE order_id = ? AND status = 'CANCELED'", Long.class, orderId)).containsExactly((Long) null);
            assertThat(notificationTypes(orderId)).containsExactly("STATUS_CHANGED", "STATUS_CHANGED", "AUTO_CANCELED");
        }
        assertError(post(SHOPPER, order(opened) + "/pay"), HttpStatus.CONFLICT, "INVALID_STATUS");
    }

    // ---- 상품이 여러 개인 방 ----

    /** 라면만, 참치만, 둘 다 산 세 사람. 어느 한 주문에도 방의 상품이 다 들어 있지 않을 수 있다. */
    @Test
    void 연_주문에_없는_상품까지_방의_상품을_모두_장보고_결제한다() {
        long room = insertRoom("FULL", PRODUCT, TUNA);
        long ramenOnly = insertOrder(room, Map.of(PRODUCT, 18));
        long tunaOnly = insertOrder(room, Map.of(TUNA, 6));
        long both = insertOrder(room, Map.of(PRODUCT, 12, TUNA, 4));
        List<Long> orders = List.of(ramenOnly, tunaOnly, both);

        assertThat(get(SHOPPER, "/api/shopper/orders/available")).hasStatusOk().bodyJson().satisfies(json -> {
            String row = "$[?(@.id == " + ramenOnly + ")]";
            json.assertThat().extractingPath(row + ".itemCount").asArray().containsExactly(2);
            json.assertThat().extractingPath(row + ".splitRoom.products[*].productId").asArray().containsExactly(124, 134);
            json.assertThat().extractingPath(row + ".splitRoom.orders[2].items[*].quantity").asArray()
                    .containsExactlyInAnyOrder(12, 4);
        });
        startShopping(ramenOnly);
        // 상품이 여러 개인 방은 첫 상품 이름과 나머지 수로 알린다
        assertThat(jdbc.queryForObject("SELECT body FROM notification WHERE order_id = ? AND user_id = ?",
                String.class, ramenOnly, SHOPPER)).isEqualTo("코스트코 대구점 · 농심 신라면 120g x 30개 외 1개 · 배송지 3곳 · 나에게 배정됐어요");

        long ramen = shopItemId(ramenOnly, PRODUCT);
        long tuna = shopItemId(ramenOnly, TUNA);
        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + ramen + "/pick")).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.items[?(@.orderItemId == " + ramen + ")].status").asArray().containsExactly("PICKED");
                    json.assertThat().extractingPath("$.items[?(@.orderItemId == " + tuna + ")].status").asArray().containsExactly("PENDING");
                });
        assertThat(itemStatus(ramenOnly, PRODUCT)).isEqualTo("PICKED");
        assertThat(itemStatus(both, PRODUCT)).isEqualTo("PICKED");
        assertThat(itemStatus(both, TUNA)).isEqualTo("PENDING");
        assertError(post(SHOPPER, order(ramenOnly) + "/items/" + ramen + "/pick"), HttpStatus.CONFLICT, "INVALID_STATUS");
        assertError(post(SHOPPER, order(ramenOnly) + "/pay"), HttpStatus.CONFLICT, "ITEMS_PENDING");
        assertThat(statuses(orders)).containsOnly("SHOPPING");

        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + tuna + "/pick")).hasStatusOk();
        assertThat(postJson(SHOPPER, order(ramenOnly) + "/receipt", "{\"matchedCount\":2,\"recognizedTotal\":48980,"
                + "\"itemPrices\":{\"" + ramen + "\":24990,\"" + tuna + "\":23990}}")).hasStatusOk().bodyJson()
                .extractingPath("$.items[*].receiptPrice").asArray().containsExactlyInAnyOrder(24990, 23990);
        assertThat(post(SHOPPER, order(ramenOnly) + "/pay")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.itemsAmount").isEqualTo(48980);
            json.assertThat().extractingPath("$.refundAmount").isEqualTo(0);
            json.assertThat().extractingPath("$.paidAmount").isEqualTo(48980);
        });
        assertThat(statuses(orders)).containsOnly("PAID");
    }

    @Test
    void 한_상품만_품절이면_그_상품만_환불하고_그것만_산_사람의_주문만_취소한다() {
        long room = insertRoom("FULL", PRODUCT, TUNA);
        long ramenOnly = insertOrder(room, Map.of(PRODUCT, 18));
        long tunaOnly = insertOrder(room, Map.of(TUNA, 6));
        long both = insertOrder(room, Map.of(PRODUCT, 12, TUNA, 4));
        long tunaCustomer = jdbc.queryForObject("SELECT customer_id FROM orders WHERE id = ?", Long.class, tunaOnly);
        jdbc.update("UPDATE users SET fcm_token = 'tuna-device' WHERE id = ?", tunaCustomer);
        // 품절로 취소될 주문을 연 채로 끝까지 처리한다
        startShopping(ramenOnly);
        long ramen = shopItemId(ramenOnly, PRODUCT);
        long tuna = shopItemId(ramenOnly, TUNA);

        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + ramen + "/sold-out")).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.splitRoom.status").isEqualTo("SHOPPING");
                    json.assertThat().extractingPath("$.splitRoom.orders[*].orderId").asArray()
                            .containsExactly((int) tunaOnly, (int) both);
                    json.assertThat().extractingPath("$.splitRoom.products[*].productId").asArray().containsExactly(134);
                    json.assertThat().extractingPath("$.splitRoom.orders[1].items[*].productId").asArray().containsExactly(134);
                    json.assertThat().extractingPath("$.refundAmount").isEqualTo(24990);
                });

        assertThat(statuses(List.of(ramenOnly, tunaOnly, both))).containsExactly("CANCELED", "SHOPPING", "SHOPPING");
        assertThat(roomStatus(room)).isEqualTo("FULL");
        // 방은 그대로여도 인원과 모인 수량이 줄어, 다른 고객의 화면도 다시 불러오게 한다
        verify(fcmSender, after(500).times(1)).sendSilent("tuna-device", Map.of("type", "SPLIT_ROOM_CHANGED",
                "roomId", String.valueOf(room), "userId", String.valueOf(tunaCustomer)));
        // 라면 18개 16,200 + 수수료 1,700 + 배달비 3,500 전액
        assertThat(jdbc.queryForMap("SELECT cancel_reason, refund_amount FROM orders WHERE id = ?", ramenOnly))
                .containsEntry("cancel_reason", "ALL_SOLD_OUT").containsEntry("refund_amount", 21400);
        assertThat(notificationTypes(ramenOnly)).last().isEqualTo("AUTO_CANCELED");
        // 둘 다 산 사람은 라면 12개 값만
        assertThat(jdbc.queryForObject("SELECT refund_amount FROM orders WHERE id = ?", Integer.class, both)).isEqualTo(10800);
        assertThat(notificationTypes(both)).last().isEqualTo("ITEM_SOLD_OUT");
        assertThat(notificationTypes(tunaOnly)).doesNotContain("ITEM_SOLD_OUT", "AUTO_CANCELED");
        assertError(post(SHOPPER, order(ramenOnly) + "/items/" + ramen + "/sold-out"), HttpStatus.CONFLICT, "INVALID_STATUS");

        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + tuna + "/pick")).hasStatusOk();
        assertThat(postJson(SHOPPER, order(ramenOnly) + "/receipt", "{\"matchedCount\":1,\"recognizedTotal\":23990,"
                + "\"itemPrices\":{\"" + tuna + "\":23990}}")).hasStatusOk();
        assertThat(post(SHOPPER, order(ramenOnly) + "/pay")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.paidAmount").isEqualTo(23990);
            json.assertThat().extractingPath("$.paidAt").isNotNull();
        });
        assertThat(post(SHOPPER, order(ramenOnly) + "/depart")).hasStatusOk();
        assertError(doorDelivered(ramenOnly), HttpStatus.CONFLICT, "INVALID_STATUS");
        assertThat(doorDelivered(tunaOnly)).hasStatusOk();
        assertThat(doorDelivered(both)).hasStatusOk().bodyJson().extractingPath("$.splitRoom.status").isEqualTo("COMPLETED");
        assertThat(statuses(List.of(ramenOnly, tunaOnly, both))).containsExactly("CANCELED", "COMPLETED", "COMPLETED");
    }

    @Test
    void 두_상품이_차례로_모두_품절이면_방이_닫힌다() {
        long room = insertRoom("FULL", PRODUCT, TUNA);
        long ramenOnly = insertOrder(room, Map.of(PRODUCT, 30));
        long tunaOnly = insertOrder(room, Map.of(TUNA, 10));
        startShopping(ramenOnly);

        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + shopItemId(ramenOnly, PRODUCT) + "/sold-out")).hasStatusOk();
        assertThat(roomStatus(room)).isEqualTo("FULL");
        assertThat(post(SHOPPER, order(ramenOnly) + "/items/" + shopItemId(ramenOnly, TUNA) + "/sold-out"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.splitRoom.status").isEqualTo("CANCELED");
                    // 앱은 목록을 null 로 받으면 응답을 읽지 못한다
                    json.assertThat().extractingPath("$.splitRoom.products").asArray().isEmpty();
                });

        assertThat(roomStatus(room)).isEqualTo("CANCELED");
        assertThat(statuses(List.of(ramenOnly, tunaOnly))).containsOnly("CANCELED");
    }

    // ---- 도우미 ----

    private void startShopping(long orderId) {
        assertThat(post(SHOPPER, order(orderId) + "/accept")).hasStatusOk();
        assertThat(postJson(SHOPPER, order(orderId) + "/arrive", AT_STORE)).hasStatusOk();
    }

    /** 쇼퍼 앱처럼 주문 상세의 items 에서 그 상품의 품목 id 를 고른다. */
    private long shopItemId(long orderId, long productId) {
        String body = new String(get(SHOPPER, order(orderId)).getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        List<Number> ids = JsonPath.read(body, "$.items[?(@.productId == " + productId + ")].orderItemId");
        return ids.getFirst().longValue();
    }

    private String itemStatus(long orderId, long productId) {
        return jdbc.queryForObject("SELECT status FROM order_item WHERE order_id = ? AND product_id = ?",
                String.class, orderId, productId);
    }

    private static String order(long orderId) {
        return "/api/shopper/orders/" + orderId;
    }

    /** JSON 응답의 id 는 Integer 로 읽힌다. */
    private static List<Object> ints(List<Long> ids) {
        return ids.stream().<Object>map(Long::intValue).toList();
    }

    private static void assertError(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    /** 수락하기 전의 배송지 한 곳. Map.of 는 null 값을 받지 않는다. */
    private static Map<String, Object> stopBeforeAccept(long orderId, String customerName, int quantity) {
        Map<String, Object> stop = new HashMap<>(Map.of("orderId", (int) orderId, "customerName", customerName,
                "items", List.of(Map.of("productId", 124, "productName", "농심 신라면 120g x 30개", "quantity", quantity)),
                "address", "대구광역시 북구 복현로", "status", "PLACED"));
        stop.put("distanceFromStoreM", null);
        return stop;
    }

    private void moveTo(long orderId, String address, String lat, String lng) {
        jdbc.update("UPDATE orders SET address = ?, address_lat = ?, address_lng = ? WHERE id = ?",
                address, lat, lng, orderId);
    }

    private List<String> statuses(List<Long> orderIds) {
        return orderIds.stream()
                .map(id -> jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id)).toList();
    }

    private List<String> itemStatuses(List<Long> orderIds) {
        return orderIds.stream()
                .map(id -> jdbc.queryForObject("SELECT status FROM order_item WHERE order_id = ?", String.class, id))
                .toList();
    }

    private long itemId(long orderId) {
        return jdbc.queryForObject("SELECT id FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    private String roomStatus(long roomId) {
        return jdbc.queryForObject("SELECT status FROM split_room WHERE id = ?", String.class, roomId);
    }

    /** 그 주문의 고객이 받은 알림 종류. 오래된 것부터. */
    private List<String> notificationTypes(long orderId) {
        return jdbc.queryForList("SELECT n.type FROM notification n JOIN orders o ON o.id = n.order_id "
                + "AND o.customer_id = n.user_id WHERE n.order_id = ? ORDER BY n.id", String.class, orderId);
    }

    private int totalOrderCount() {
        return jdbc.queryForObject("SELECT total_order_count FROM product WHERE id = ?", Integer.class, PRODUCT);
    }

    /** productIds 를 비우면 라면만 나누는 방이다. */
    private long insertRoom(String status, long... productIds) {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", 2, "title", "라면 한 봉지도 좋아요",
                "status", status, "delivery_date", "2026-12-26", "closes_at", "2026-12-26 00:00:00"));
        for (long productId : productIds.length == 0 ? new long[] {PRODUCT} : productIds) {
            jdbc.update("INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price) "
                    + "SELECT ?, id, price, share_unit_count, CEIL(price / share_unit_count / 100) * 100 "
                    + "FROM product WHERE id = ?", roomId, productId);
        }
        return roomId;
    }

    private List<Long> insertOrders(long roomId, int... quantities) {
        return Arrays.stream(quantities).mapToObj(quantity -> insertOrder(roomId, quantity)).toList();
    }

    /** 새 고객이 신라면 낱개를 주문한다. roomId 가 null 이면 일반 주문이고, 일반 주문에만 배송 시간대가 있다. */
    private long insertOrder(Long roomId, int quantity) {
        return insertOrder(roomId, Map.of(PRODUCT, quantity));
    }

    /** quantities 는 상품 id 와 낱개 수. */
    private long insertOrder(Long roomId, Map<Long, Integer> quantities) {
        Map<Long, Integer> unitPrices = Map.of(PRODUCT, 900, TUNA, 2400);
        int itemAmount = quantities.entrySet().stream().mapToInt(e -> unitPrices.get(e.getKey()) * e.getValue()).sum();
        int fee = (itemAmount / 10 + 99) / 100 * 100;
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", insertUser("김소분", "CUSTOMER"));
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("status", "PLACED");
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("delivery_date", "2026-12-26");
        order.put("delivery_time", roomId == null ? "16:00" : null);
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", itemAmount);
        order.put("fee", fee);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", itemAmount + fee + 3500);
        long orderId = insert("orders", order);
        quantities.forEach((productId, quantity) -> jdbc.update(
                "INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                        + "SELECT ?, id, name, ?, ? FROM product WHERE id = ?",
                orderId, quantity, unitPrices.get(productId), productId));
        return orderId;
    }

    private long insertApprovedShopper() {
        long id = insertUser("테스트쇼퍼", "SHOPPER");
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status) VALUES (?, '/x.jpg', 'APPROVED')", id);
        return id;
    }

    private long insertUser(String name, String role) {
        return insert("users", Map.of("email", "split-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", name, "phone", "010-0000-9999", "role", role));
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }

    private MvcTestResult get(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult post(long userId, String uri) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult postJson(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult join(long customerId, long roomId) {
        return mvc.post().uri("/api/split-rooms/" + roomId + "/orders")
                .header("X-User-Id", customerId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"productId\":124,\"quantity\":2}],\"address\":\"대구광역시 북구 복현로 100\","
                        + "\"latitude\":35.8945,\"longitude\":128.6205}")
                .exchange();
    }

    /**
     * 한 행을 잠근 채 요청을 차례로 보내고, 모두 잠금을 기다리게 된 뒤 한꺼번에 푼다.
     * 요청끼리 행을 잠그는 순서가 다르면 우연에 기대지 않고 교착된다.
     */
    @SafeVarargs
    private List<MvcTestResult> sendWhileLocked(String table, long id, Callable<MvcTestResult>... requests)
            throws Exception {
        JdbcTemplate root = new JdbcTemplate(
                new DriverManagerDataSource(mysql.getJdbcUrl(), "root", mysql.getPassword()));
        List<Future<MvcTestResult>> sent = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.length)) {
            tx.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE", Long.class, id);
                for (Callable<MvcTestResult> request : requests) {
                    sent.add(pool.submit(request));
                    long deadline = System.nanoTime() + 3_000_000_000L;
                    while (System.nanoTime() < deadline && root.queryForObject("SELECT COUNT(DISTINCT "
                            + "REQUESTING_ENGINE_TRANSACTION_ID) FROM performance_schema.data_lock_waits",
                            Integer.class) < sent.size()) {
                        Thread.onSpinWait();
                    }
                }
            });
        }
        List<MvcTestResult> results = new ArrayList<>();
        for (Future<MvcTestResult> result : sent) {
            results.add(result.get());
        }
        return results;
    }

    private MvcTestResult doorDelivered(long orderId) {
        return doorDelivered(SHOPPER, orderId);
    }

    private MvcTestResult doorDelivered(long shopperId, long orderId) {
        MockMultipartFile photo = new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg());
        return mvc.post().uri(order(orderId) + "/door-delivered").multipart().file(photo)
                .header("X-User-Id", shopperId).header("X-User-Role", "SHOPPER").exchange();
    }
}
