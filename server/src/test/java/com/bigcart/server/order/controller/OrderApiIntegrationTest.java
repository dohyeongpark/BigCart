package com.bigcart.server.order.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 고객 주문 API 통합 테스트 (실제 MySQL). 핵심 흐름과 주요 예외만 확인한다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2 = 민지(주문 #1~#3 보유), 고객 101 = 후기 작성자, 쇼퍼 3.
 * 상품 124 = 신라면 24,990원, 상품 2 = 아몬드 21,990원. 수수료 10%, 배송비 3,500원(할증 꺼짐).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class OrderApiIntegrationTest {

    static final long CUSTOMER = 2;
    static final long OTHER_CUSTOMER = 101;
    /** 대구점에서 약 1.3km 떨어진 배송지 */
    static final String NEAR = "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205";
    /** 서울시청: 대구점에서 200km 넘게 떨어진 배송지 */
    static final String FAR = "\"address\":\"서울특별시 중구 세종대로 110\",\"latitude\":37.5665,\"longitude\":126.9780";
    static final String ITEMS = "\"items\":[{\"productId\":124,\"quantity\":2},{\"productId\":2,\"quantity\":1}]";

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

    @Test
    void 견적과_주문_금액이_같고_주문이_PLACED로_저장된다() throws Exception {
        // 상품 24,990×2 + 21,990 = 71,970, 수수료 7,197 → 7,200, 배송비 3,500 → 82,670
        assertThat(postJson(CUSTOMER, "/api/orders/quote",
                "{\"storeId\":1," + ITEMS + "," + NEAR + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.itemsAmount").isEqualTo(71970);
                    json.assertThat().extractingPath("$.serviceFee").isEqualTo(7200);
                    json.assertThat().extractingPath("$.deliveryFee").isEqualTo(3500);
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(true);
                });

        long orderId = createOrder(NEAR);

        Map<String, Object> order = jdbc.queryForMap(
                "SELECT status, approved_amount, request_note FROM orders WHERE id = ?", orderId);
        assertThat(order.get("status")).isEqualTo("PLACED");
        assertThat(order.get("approved_amount")).isEqualTo(82670);
        assertThat(order.get("request_note")).isEqualTo("벨 눌러 주세요");
        assertThat(get(CUSTOMER, "/api/orders/" + orderId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("PLACED");
                    json.assertThat().extractingPath("$.items.length()").isEqualTo(2);
                    json.assertThat().extractingPath("$.items[0].price").isEqualTo(24990);
                    // 시드 상품 124(신라면)의 사진 주소를 그대로 준다
                    json.assertThat().extractingPath("$.items[0].imageUrl").isEqualTo(
                            "https://www.costco.co.kr/medias/sys_master/images/he9/h9a/9867844190238.jpg");
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.history[0].status").isEqualTo("PLACED");
                });
    }

    @Test
    void 접수_상태면_취소되고_배정_후에는_ORDER_NOT_CANCELABLE이다() throws Exception {
        long placed = createOrder(NEAR);
        assertThat(post(CUSTOMER, "/api/orders/" + placed + "/cancel"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("CANCELED");
                    json.assertThat().extractingPath("$.refundAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(0);
                });

        long assigned = createOrder(NEAR);
        jdbc.update("UPDATE orders SET status = 'ASSIGNED', shopper_id = 3 WHERE id = ?", assigned);
        assertThat(post(CUSTOMER, "/api/orders/" + assigned + "/cancel"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("ORDER_NOT_CANCELABLE");
    }

    @Test
    void 고객이_취소한_주문은_목록에서_결제_금액_0_환불액은_승인_금액으로_보인다() throws Exception {
        long canceled = createOrder(NEAR);
        assertThat(post(CUSTOMER, "/api/orders/" + canceled + "/cancel")).hasStatusOk();

        String row = "$[?(@.id == " + canceled + ")]";
        assertThat(get(CUSTOMER, "/api/orders"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath(row + ".status").asArray().containsExactly("CANCELED");
                    json.assertThat().extractingPath(row + ".totalAmount").asArray().containsExactly(0);
                    json.assertThat().extractingPath(row + ".refundAmount").asArray().containsExactly(82670);
                });
    }

    @Test
    void 옛_앱이_receiveType과_lockerId를_보내도_견적과_주문이_된다() throws Exception {
        String legacy = "\"receiveType\":\"DELIVERY\",\"lockerId\":9,";
        assertThat(postJson(CUSTOMER, "/api/orders/quote",
                "{\"storeId\":1," + legacy + ITEMS + "," + NEAR + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(true);
                });

        MvcTestResult created = postJson(CUSTOMER, "/api/orders",
                "{\"storeId\":1," + legacy + ITEMS + "," + NEAR + "}");
        assertThat(created).hasStatusOk();
        long orderId = orderIdOf(created);
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("PLACED");
    }

    @Test
    void 배송지가_20km_밖이면_견적은_배송_불가이고_주문은_OUT_OF_DELIVERY_RANGE다() {
        assertThat(postJson(CUSTOMER, "/api/orders/quote", "{\"storeId\":1," + ITEMS + "," + FAR + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(false);
                    json.assertThat().extractingPath("$.deliveryUnavailableReason").asString().contains("20km");
                });
        assertThat(postJson(CUSTOMER, "/api/orders", "{\"storeId\":1," + ITEMS + "," + FAR + "}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("OUT_OF_DELIVERY_RANGE");
    }

    @Test
    void 실버_등급이면_대행_수수료를_10퍼센트_할인하고_주문에_할인율을_남긴다() throws Exception {
        // Stamp 3개 = 실버. 수수료 71,970 × 10% × 0.9 = 6,477.3 → 6,500, 결제 예정 71,970 + 6,500 + 3,500 = 81,970
        jdbc.update("UPDATE users SET stamp_count = 3 WHERE id = ?", OTHER_CUSTOMER);
        try {
            assertThat(postJson(OTHER_CUSTOMER, "/api/orders/quote", "{\"storeId\":1," + ITEMS + "," + NEAR + "}"))
                    .hasStatusOk().bodyJson().satisfies(json -> {
                        json.assertThat().extractingPath("$.serviceFee").isEqualTo(6500);
                        json.assertThat().extractingPath("$.totalAmount").isEqualTo(81970);
                        json.assertThat().extractingPath("$.grade").isEqualTo("SILVER");
                        json.assertThat().extractingPath("$.feeDiscountPercent").isEqualTo(10);
                    });

            MvcTestResult created = postJson(OTHER_CUSTOMER, "/api/orders",
                    "{\"storeId\":1," + ITEMS + "," + NEAR + "}");
            assertThat(created).hasStatusOk();
            long orderId = Long.parseLong(created.getResponse().getContentAsString().replaceAll("\\D+", ""));
            Map<String, Object> order = jdbc.queryForMap(
                    "SELECT approved_amount, discount_rate FROM orders WHERE id = ?", orderId);
            assertThat(order.get("approved_amount")).isEqualTo(81970);
            assertThat((BigDecimal) order.get("discount_rate")).isEqualByComparingTo("0.10");
        } finally {
            jdbc.update("UPDATE users SET stamp_count = 0 WHERE id = ?", OTHER_CUSTOMER);
        }
    }

    @Test
    void 남의_주문은_404_NOT_FOUND다() {
        // 시드 주문 #1 은 고객 2 의 주문이다
        assertThat(get(OTHER_CUSTOMER, "/api/orders/1"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    // ---- 권한 · 입력 검증 ----

    @Test
    void 남의_주문을_취소하려_하면_404이고_주문은_그대로다() {
        // 시드 주문 #1 은 고객 2 의 주문이다
        String before = jdbc.queryForObject("SELECT status FROM orders WHERE id = 1", String.class);

        assertThat(post(OTHER_CUSTOMER, "/api/orders/1/cancel"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");

        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = 1", String.class)).isEqualTo(before);
    }

    @Test
    void 남의_주문_취소는_주문_행이_잠겨_있어도_기다리지_않고_404다() throws Exception {
        long orderId = createOrder(NEAR);
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                // 다른 트랜잭션(예: 쇼퍼의 수락)이 주문 행을 잠그고 있다. 남의 취소 요청이 이 행을 잠그려 들면 여기서 멈춘다.
                lock.executeQuery("SELECT id FROM orders WHERE id = " + orderId + " FOR UPDATE");
                CompletableFuture<MvcTestResult> canceling = CompletableFuture.supplyAsync(
                        () -> post(OTHER_CUSTOMER, "/api/orders/" + orderId + "/cancel"));

                assertThat(canceling.get(10, TimeUnit.SECONDS))
                        .hasStatus(HttpStatus.NOT_FOUND)
                        .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
            } finally {
                holder.rollback();
            }
        }
    }

    @Test
    void 쇼퍼가_고객_주문_API를_부르면_403_FORBIDDEN이다() {
        String body = "{\"storeId\":1," + ITEMS + "," + NEAR + "}";
        List<MvcTestResult> results = List.of(
                asShopper(mvc.post().uri("/api/orders/quote").contentType(MediaType.APPLICATION_JSON).content(body)),
                asShopper(mvc.post().uri("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body)),
                asShopper(mvc.get().uri("/api/orders")),
                asShopper(mvc.get().uri("/api/orders/1")),
                asShopper(mvc.post().uri("/api/orders/1/cancel")),
                asShopper(mvc.get().uri("/api/delivery-slots")));

        for (MvcTestResult result : results) {
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN)
                    .bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        }
    }

    @Test
    void 수량이_0이거나_1000이면_400_INVALID_INPUT이다() {
        for (int quantity : new int[] {0, 1000}) {
            String body = "{\"storeId\":1,\"items\":[{\"productId\":124,\"quantity\":" + quantity + "}]," + NEAR + "}";
            for (String uri : List.of("/api/orders/quote", "/api/orders")) {
                assertThat(postJson(CUSTOMER, uri, body))
                        .hasStatus(HttpStatus.BAD_REQUEST)
                        .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
            }
        }
    }

    @Test
    void 품목이_101개면_400_ORDER_ITEM_LIMIT_EXCEEDED이다() {
        String items = IntStream.range(0, 101).mapToObj(i -> "{\"productId\":124,\"quantity\":1}")
                .collect(Collectors.joining(",", "\"items\":[", "]"));
        String body = "{\"storeId\":1," + items + "," + NEAR + "}";
        for (String uri : List.of("/api/orders/quote", "/api/orders")) {
            assertThat(postJson(CUSTOMER, uri, body))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("ORDER_ITEM_LIMIT_EXCEEDED");
        }
    }

    // ---- 담당 쇼퍼 이름 · 전화번호 ----

    @Test
    void 쇼퍼_전화번호는_쇼퍼가_맡아_일하는_동안에만_주고_이름은_가린_실명이다() throws Exception {
        // 시드 쇼퍼 3 = 이쇼퍼, 010-0000-0002, 닉네임 없음
        long orderId = createOrder(NEAR);
        try {
            assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.shopperName").isNull();
                json.assertThat().extractingPath("$.shopperPhone").isNull();
            });

            for (String status : List.of("ASSIGNED", "SHOPPING", "PAID", "DELIVERING")) {
                jdbc.update("UPDATE orders SET status = ?, shopper_id = 3 WHERE id = ?", status, orderId);
                assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo(status);
                    json.assertThat().extractingPath("$.shopperName").isEqualTo("이○○");
                    json.assertThat().extractingPath("$.shopperPhone").isEqualTo("010-0000-0002");
                });
            }

            for (String status : List.of("COMPLETED", "CANCELED")) {
                jdbc.update("UPDATE orders SET status = ? WHERE id = ?", status, orderId);
                assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo(status);
                    json.assertThat().extractingPath("$.shopperName").isEqualTo("이○○");
                    json.assertThat().extractingPath("$.shopperPhone").isNull();
                });
            }
        } finally {
            jdbc.update("UPDATE orders SET status = 'CANCELED' WHERE id = ?", orderId);
        }
    }

    @Test
    void 쇼퍼에게_닉네임이_있으면_이름_대신_닉네임을_준다() throws Exception {
        long orderId = createOrder(NEAR);
        jdbc.update("UPDATE users SET nickname = '빠른쇼퍼' WHERE id = 3");
        try {
            jdbc.update("UPDATE orders SET status = 'ASSIGNED', shopper_id = 3 WHERE id = ?", orderId);

            assertThat(get(CUSTOMER, "/api/orders/" + orderId))
                    .hasStatusOk().bodyJson().extractingPath("$.shopperName").isEqualTo("빠른쇼퍼");
        } finally {
            jdbc.update("UPDATE users SET nickname = NULL WHERE id = 3");
            jdbc.update("UPDATE orders SET status = 'CANCELED' WHERE id = ?", orderId);
        }
    }

    // ---- 고객이 본 금액(expectedAmount) ----

    @Test
    void 고객이_본_금액이_서버_계산과_같으면_주문이_만들어진다() throws Exception {
        MvcTestResult result = postJson(CUSTOMER, "/api/orders",
                "{\"storeId\":1," + ITEMS + "," + NEAR + ",\"expectedAmount\":82670}");

        assertThat(result).hasStatusOk();
        assertThat(jdbc.queryForObject("SELECT approved_amount FROM orders WHERE id = ?", Integer.class,
                orderIdOf(result))).isEqualTo(82670);
    }

    @Test
    void 견적_뒤에_상품_가격이_바뀌면_409_ORDER_AMOUNT_CHANGED이고_주문은_생기지_않는다() throws Exception {
        long customer = newCustomer();
        String body = "{\"storeId\":1," + ITEMS + "," + NEAR;
        int quoted = JsonPath.read(postJson(customer, "/api/orders/quote", body + "}")
                .getResponse().getContentAsString(), "$.totalAmount");
        assertThat(quoted).isEqualTo(82670);

        // 상품 2(아몬드) 21,990 → 22,990. 견적 화면을 보는 사이 가격이 올랐다.
        jdbc.update("UPDATE product SET price = 22990 WHERE id = 2");
        try {
            assertThat(postJson(customer, "/api/orders", body + ",\"expectedAmount\":" + quoted + "}"))
                    .hasStatus(HttpStatus.CONFLICT)
                    .bodyJson().extractingPath("$.code").isEqualTo("ORDER_AMOUNT_CHANGED");
            assertThat(orderCount(customer)).isZero();

            // 금액을 보내지 않는 옛 앱은 지금처럼 새 가격으로 주문된다.
            MvcTestResult old = postJson(customer, "/api/orders", body + "}");
            assertThat(old).hasStatusOk();
            assertThat(jdbc.queryForObject("SELECT approved_amount FROM orders WHERE id = ?", Integer.class,
                    orderIdOf(old))).isEqualTo(83770);
        } finally {
            jdbc.update("UPDATE product SET price = 21990 WHERE id = 2");
            cancelAll(customer);
        }
    }

    // ---- 같은 주문 다시 보내기(clientOrderKey) ----

    @Test
    void 같은_키로_두_번_보내면_주문은_한_건이고_같은_주문_번호를_돌려준다() throws Exception {
        long customer = newCustomer();
        String key = UUID.randomUUID().toString();
        String body = "{\"storeId\":1," + ITEMS + "," + NEAR + ",\"clientOrderKey\":\"" + key + "\"";
        try {
            MvcTestResult first = postJson(customer, "/api/orders", body + "}");
            assertThat(first).hasStatusOk();
            long orderId = orderIdOf(first);

            // 다시 보낸 요청은 금액 확인 같은 다른 검사 없이 처음 주문을 돌려준다.
            MvcTestResult second = postJson(customer, "/api/orders", body + ",\"expectedAmount\":1}");
            assertThat(second).hasStatusOk();
            assertThat(orderIdOf(second)).isEqualTo(orderId);

            assertThat(orderCount(customer)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_status_history WHERE order_id = ?",
                    Integer.class, orderId)).isEqualTo(1);
            // 접수 알림도 한 번만 남는다
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE order_id = ?",
                    Integer.class, orderId)).isEqualTo(1);
        } finally {
            cancelAll(customer);
        }
    }

    @Test
    void 다른_고객이_같은_키를_보내면_따로_주문된다() throws Exception {
        long one = newCustomer();
        long other = newCustomer();
        String body = "{\"storeId\":1," + ITEMS + "," + NEAR + ",\"clientOrderKey\":\"same-key\"}";
        try {
            MvcTestResult first = postJson(one, "/api/orders", body);
            MvcTestResult second = postJson(other, "/api/orders", body);

            assertThat(first).hasStatusOk();
            assertThat(second).hasStatusOk();
            assertThat(orderIdOf(second)).isNotEqualTo(orderIdOf(first));
            assertThat(orderCount(one)).isEqualTo(1);
            assertThat(orderCount(other)).isEqualTo(1);
        } finally {
            cancelAll(one);
            cancelAll(other);
        }
    }

    @Test
    void 키가_없으면_같은_내용이어도_매번_새_주문이다() throws Exception {
        long customer = newCustomer();
        String body = "{\"storeId\":1," + ITEMS + "," + NEAR + "}";
        try {
            assertThat(orderIdOf(postJson(customer, "/api/orders", body)))
                    .isNotEqualTo(orderIdOf(postJson(customer, "/api/orders", body)));
            assertThat(orderCount(customer)).isEqualTo(2);
        } finally {
            cancelAll(customer);
        }
    }

    @Test
    void 같은_키의_주문이_동시에_저장되면_나중_요청은_먼저_저장된_주문_번호를_받는다() throws Exception {
        long customer = newCustomer();
        String key = UUID.randomUUID().toString();
        try (Connection first = dataSource.getConnection()) {
            first.setAutoCommit(false);
            long firstOrderId;
            // 먼저 온 요청이 주문을 저장했지만 아직 커밋하지 않았다. 나중 요청의 조회에는 이 주문이 보이지 않는다.
            try (PreparedStatement insert = first.prepareStatement(
                    "INSERT INTO orders (customer_id, store_id, client_order_key, address, address_lat, address_lng,"
                            + " fee_rate, item_amount, fee, delivery_fee, approved_amount)"
                            + " VALUES (?, 1, ?, '대구광역시 북구 복현로 100', 35.8945, 128.6205, 0.100, 71970, 7200, 3500, 82670)",
                    Statement.RETURN_GENERATED_KEYS)) {
                insert.setLong(1, customer);
                insert.setString(2, key);
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    keys.next();
                    firstOrderId = keys.getLong(1);
                }
            }
            CompletableFuture<MvcTestResult> second = CompletableFuture.supplyAsync(() -> postJson(customer,
                    "/api/orders", "{\"storeId\":1," + ITEMS + "," + NEAR + ",\"clientOrderKey\":\"" + key + "\"}"));
            // 나중 요청이 저장하다가 UNIQUE 키에서 기다릴 시간을 준 뒤 먼저 온 요청을 커밋한다.
            Thread.sleep(1500);
            assertThat(second).isNotDone();
            first.commit();

            MvcTestResult result = second.get(10, TimeUnit.SECONDS);
            assertThat(result).hasStatusOk();
            assertThat(orderIdOf(result)).isEqualTo(firstOrderId);
            assertThat(orderCount(customer)).isEqualTo(1);
        } finally {
            cancelAll(customer);
        }
    }

    @Test
    void 키가_64자를_넘으면_400_INVALID_INPUT이다() {
        assertThat(postJson(CUSTOMER, "/api/orders",
                "{\"storeId\":1," + ITEMS + "," + NEAR + ",\"clientOrderKey\":\"" + "k".repeat(65) + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    // ---- 주문 목록 나눠 읽기 ----

    @Test
    void 주문_목록을_size와_beforeId로_나눠_읽어_이으면_전체와_같다() throws Exception {
        long customer = newCustomer();
        try {
            List<Long> created = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                created.add(orderIdOf(postJson(customer, "/api/orders", "{\"storeId\":1," + ITEMS + "," + NEAR + "}")));
            }
            // 주문 번호 순서와 주문 시각 순서를 어긋나게 하고, 같은 시각도 섞는다(초 단위 5,1,5,3,2,2,2).
            int[] seconds = {5, 1, 5, 3, 2, 2, 2};
            for (int i = 0; i < created.size(); i++) {
                jdbc.update("UPDATE orders SET created_at = TIMESTAMP('2026-12-20 10:00:00') + INTERVAL ? SECOND"
                        + " WHERE id = ?", seconds[i], created.get(i));
            }
            // 최근 주문부터, 시각이 같으면 주문 번호가 큰 것부터
            List<Long> expected = IntStream.range(0, created.size()).boxed()
                    .sorted(Comparator.<Integer>comparingInt(i -> seconds[i]).thenComparingLong(created::get).reversed())
                    .map(created::get).toList();

            assertThat(orderIds(get(customer, "/api/orders"))).isEqualTo(expected);
            assertThat(orderIds(get(customer, "/api/orders?size=100"))).isEqualTo(expected);
            // 최대(100)보다 큰 size 는 100 으로 본다
            assertThat(orderIds(get(customer, "/api/orders?size=1000"))).isEqualTo(expected);

            List<Long> paged = new ArrayList<>();
            List<Long> page = orderIds(get(customer, "/api/orders?size=3"));
            while (!page.isEmpty()) {
                assertThat(page).hasSizeLessThanOrEqualTo(3);
                paged.addAll(page);
                page = orderIds(get(customer, "/api/orders?size=3&beforeId=" + paged.getLast()));
            }
            assertThat(paged).isEqualTo(expected);

            // 남의 주문 번호(시드 주문 #1 은 고객 2 의 것)나 없는 번호를 기준으로 주면 빈 목록이다
            assertThat(orderIds(get(customer, "/api/orders?beforeId=1"))).isEmpty();
            assertThat(orderIds(get(customer, "/api/orders?beforeId=999999999"))).isEmpty();
            assertThat(get(customer, "/api/orders?size=0"))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        } finally {
            cancelAll(customer);
        }
    }

    @Test
    void 주문_목록은_size를_안_주면_50건까지만_준다() throws Exception {
        long customer = newCustomer();
        try {
            // 금액·품목 없이 목록에 나오는 값만 채운 주문 51건
            jdbc.batchUpdate("INSERT INTO orders (customer_id, store_id, status, address, address_lat, address_lng,"
                            + " fee_rate, item_amount, fee, delivery_fee, approved_amount, refund_amount, final_amount,"
                            + " cancel_reason, canceled_at)"
                            + " VALUES (?, 1, 'CANCELED', '대구광역시 북구 복현로 100', 35.8945, 128.6205,"
                            + " 0.100, 1000, 100, 3500, 4600, 4600, 0, 'CUSTOMER', NOW())",
                    IntStream.range(0, 51).mapToObj(i -> new Object[] {customer}).toList());

            List<Long> firstPage = orderIds(get(customer, "/api/orders"));
            assertThat(firstPage).hasSize(50);
            assertThat(orderIds(get(customer, "/api/orders?beforeId=" + firstPage.getLast()))).hasSize(1);
        } finally {
            jdbc.update("DELETE FROM orders WHERE customer_id = ?", customer);
        }
    }

    /** 다른 테스트의 주문과 섞이지 않게 쓰는 새 고객. */
    private long newCustomer() {
        String email = "order-test-" + UUID.randomUUID() + "@bigcart.test";
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role)"
                + " VALUES (?, 'x', '주문테스트', '010-0000-9999', 'CUSTOMER')", email);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private int orderCount(long customerId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id = ?", Integer.class, customerId);
    }

    /** 테스트가 만든 접수 주문이 다른 테스트의 쇼퍼 주문 목록에 남지 않게 취소로 돌린다. */
    private void cancelAll(long customerId) {
        jdbc.update("UPDATE orders SET status = 'CANCELED', cancel_reason = 'CUSTOMER',"
                + " refund_amount = approved_amount, final_amount = 0, canceled_at = NOW()"
                + " WHERE customer_id = ? AND status = 'PLACED'", customerId);
    }

    private static long orderIdOf(MvcTestResult created) throws Exception {
        return ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.orderId")).longValue();
    }

    private static List<Long> orderIds(MvcTestResult list) throws Exception {
        List<Number> ids = JsonPath.read(list.getResponse().getContentAsString(), "$[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private MvcTestResult asShopper(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", 3).header("X-User-Role", "SHOPPER").exchange();
    }

    private long createOrder(String destination) throws Exception {
        MvcTestResult result = postJson(CUSTOMER, "/api/orders",
                "{\"storeId\":1," + ITEMS + "," + destination
                        + ",\"requestNote\":\"벨 눌러 주세요\"}");
        assertThat(result).hasStatusOk();
        return Long.parseLong(result.getResponse().getContentAsString().replaceAll("\\D+", ""));
    }

    private MvcTestResult get(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult post(long userId, String uri) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult postJson(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
