package com.ssafy.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * 쇼퍼 주문 API 통합 테스트 (실제 MySQL). 핵심 흐름과 주요 예외만 확인한다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2, 승인 쇼퍼 3, 승인 대기 쇼퍼 4.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ShopperOrderApiIntegrationTest {

    static final long SHOPPER = 3;
    static final long PENDING_SHOPPER = 4;
    static final double STORE_LAT = 35.9063700;
    static final double STORE_LNG = 128.6180920;

    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 수락부터_문_앞_배달_완료까지_한_흐름을_처리한다() {
        long orderId = insertOrder("PLACED", null, 24990, 16990);
        List<Long> items = itemIds(orderId);
        int stampsBefore = stampCount(2);
        int orderCountBefore = totalOrderCount(124);

        // 쇼퍼에게는 고객 실명을 보내지 않는다. 닉네임이 없으면 가린 이름, 있으면 닉네임(후기 작성자와 같은 규칙)
        assertThat(get(SHOPPER, "/api/shopper/orders/available"))
                .hasStatusOk().bodyJson().extractingPath("$[?(@.id == " + orderId + ")].customerName")
                .asArray().containsExactly("김○○");
        // 이 클래스의 테스트는 같은 DB 를 쓰므로 시드 고객 2의 닉네임은 확인 뒤 되돌린다
        jdbc.update("UPDATE users SET nickname = '장보기왕' WHERE id = 2");
        try {
            // 수락 응답에 매장 좌표가 있어야 앱이 매장까지 거리·길 찾기를 띄운다
            assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/accept"))
                    .hasStatusOk().bodyJson().satisfies(json -> {
                        json.assertThat().extractingPath("$.status").isEqualTo("ASSIGNED");
                        json.assertThat().extractingPath("$.customerName").isEqualTo("장보기왕");
                        json.assertThat().extractingPath("$.storeLatitude").isEqualTo(STORE_LAT);
                        json.assertThat().extractingPath("$.storeLongitude").isEqualTo(STORE_LNG);
                        // 품목마다 상품 사진 주소(시드 상품 124)가 있어야 쇼퍼가 매장에서 상품을 알아본다
                        json.assertThat().extractingPath("$.items[0].imageUrl").isEqualTo(
                                "https://www.costco.co.kr/medias/sys_master/images/he9/h9a/9867844190238.jpg");
                    });
        } finally {
            jdbc.update("UPDATE users SET nickname = NULL WHERE id = 2");
        }
        assertThat(postJson(SHOPPER, "/api/shopper/orders/" + orderId + "/arrive",
                "{\"latitude\":" + STORE_LAT + ",\"longitude\":" + STORE_LNG + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("SHOPPING");
                    json.assertThat().extractingPath("$.arrivedAt").isNotNull();
                });
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + items.get(0) + "/pick"))
                .hasStatusOk();
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + items.get(1) + "/sold-out"))
                .hasStatusOk().bodyJson().extractingPath("$.refundAmount").isEqualTo(16990);

        int approved = approvedAmount(orderId);
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/pay"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("PAID");
                    json.assertThat().extractingPath("$.paidAmount").isEqualTo(approved - 16990);
                });
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/depart"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("DELIVERING");
        assertThat(doorDelivered(SHOPPER, orderId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("COMPLETED");
                    json.assertThat().extractingPath("$.receiveType").isEqualTo("DELIVERY");
                    json.assertThat().extractingPath("$.requestNote").isEqualTo("문 앞에 두고 벨 눌러 주세요");
                });

        assertThat(jdbc.queryForObject("SELECT delivery_photo_url FROM orders WHERE id = ?", String.class, orderId))
                .startsWith("/uploads/door/" + orderId + "-");
        assertThat(jdbc.queryForList(
                "SELECT status FROM order_status_history WHERE order_id = ? ORDER BY id", String.class, orderId))
                .containsExactly("ASSIGNED", "SHOPPING", "PAID", "DELIVERING", "COMPLETED");
        // 받은 주문 한 건마다 고객에게 Stamp 1개 (F14)
        assertThat(stampCount(2)).isEqualTo(stampsBefore + 1);
        assertThat(jdbc.queryForObject("SELECT user_id FROM stamp_history WHERE order_id = ?", Long.class, orderId))
                .isEqualTo(2L);
        // 받은 주문에서 담은(PICKED) 수량만 상품 누적 주문 수에 더한다. 두 품목 모두 상품 124 이고 하나는 품절이라 +1
        assertThat(totalOrderCount(124)).isEqualTo(orderCountBefore + 1);
    }

    @Test
    void 영수증_사진과_요약을_올리면_저장되고_영수증_없이도_결제된다() {
        long withReceipt = insertOrder("SHOPPING", SHOPPER, 21990, 39990);
        long withoutReceipt = insertOrder("SHOPPING", SHOPPER, 21990);
        for (long orderId : List.of(withReceipt, withoutReceipt)) {
            for (long itemId : itemIds(orderId)) {
                assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + itemId + "/pick")).hasStatusOk();
            }
        }

        // 폰이 계산한 숫자는 검증 없이 그대로 기록한다(주문 합계와 달라도 된다)
        assertThat(uploadReceipt(SHOPPER, withReceipt, "1", "61380"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.receiptImageUrl").asString()
                            .startsWith("/uploads/receipt/" + withReceipt + "-");
                    json.assertThat().extractingPath("$.receiptMatchCount").isEqualTo(1);
                    json.assertThat().extractingPath("$.receiptTotal").isEqualTo(61380);
                });
        assertThat(post(SHOPPER, "/api/shopper/orders/" + withReceipt + "/pay"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PAID");

        assertThat(post(SHOPPER, "/api/shopper/orders/" + withoutReceipt + "/pay"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("PAID");
                    json.assertThat().extractingPath("$.receiptImageUrl").isNull();
                });
    }

    @Test
    void 사진이_아닌_파일은_영수증과_문_앞_사진으로_받지_않고_사진은_형식에_맞는_확장자로_저장한다() {
        long shopping = insertOrder("SHOPPING", SHOPPER, 21990);
        long delivering = insertOrder("DELIVERING", SHOPPER, 21990);
        MockMultipartFile html = new MockMultipartFile("image", "receipt.jpg", "text/html", "<script>".getBytes());
        MockMultipartFile png = new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3});
        MockMultipartFile doorText = new MockMultipartFile("photo", "door.jpg", "text/plain", new byte[] {1, 2, 3});

        assertThat(upload(shopping, "/receipt", html))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(upload(delivering, "/door-delivered", doorText))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(upload(shopping, "/receipt", png))
                .hasStatusOk().bodyJson().extractingPath("$.receiptImageUrl").asString().endsWith(".png");
    }

    @Test
    void 영수증을_다시_올리면_앞_사진_파일을_지운다() throws Exception {
        long orderId = insertOrder("SHOPPING", SHOPPER, 21990);
        String first = JsonPath.read(uploadReceipt(SHOPPER, orderId, "1", "21990")
                .getResponse().getContentAsString(), "$.receiptImageUrl");
        String second = JsonPath.read(uploadReceipt(SHOPPER, orderId, "1", "21990")
                .getResponse().getContentAsString(), "$.receiptImageUrl");

        assertThat(Files.exists(uploadDir.resolve(first.substring("/uploads/".length())))).isFalse();
        assertThat(Files.exists(uploadDir.resolve(second.substring("/uploads/".length())))).isTrue();
    }

    @Test
    void 두_쇼퍼가_동시에_수락하면_한_명만_성공한다() throws Exception {
        long otherShopper = insertApprovedShopper();
        long orderId = insertOrder("PLACED", null, 24990);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<MvcTestResult>> results = new ArrayList<>();
        for (long shopper : List.of(SHOPPER, otherShopper)) {
            Callable<MvcTestResult> call = () -> {
                start.await();
                return mvc.post().uri("/api/shopper/orders/" + orderId + "/accept")
                        .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
            };
            results.add(pool.submit(call));
        }
        start.countDown();
        List<MvcTestResult> done = new ArrayList<>();
        for (Future<MvcTestResult> f : results) {
            done.add(f.get());
        }
        pool.shutdown();

        assertThat(done).filteredOn(r -> r.getResponse().getStatus() == 200).hasSize(1);
        assertThat(done).filteredOn(r -> r.getResponse().getStatus() == 409).singleElement()
                .satisfies(r -> assertThat(r.getResponse().getContentAsString()).contains("ORDER_ALREADY_ASSIGNED"));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ?", Integer.class, orderId)).isEqualTo(1);
    }

    @Test
    void 매장_반경_밖에서_장보기를_시작하면_NOT_AT_STORE_로_거부한다() {
        long orderId = insertOrder("ASSIGNED", SHOPPER, 24990);

        // 매장에서 약 1.3km 떨어진 곳
        assertThat(postJson(SHOPPER, "/api/shopper/orders/" + orderId + "/arrive",
                "{\"latitude\":35.8945,\"longitude\":128.6205}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_AT_STORE");
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("ASSIGNED");
    }

    @Test
    void 모든_품목이_품절되면_주문을_자동_취소하고_전액_환불한다() {
        long orderId = insertOrder("SHOPPING", SHOPPER, 24990, 16990);
        List<Long> items = itemIds(orderId);

        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + items.get(0) + "/sold-out"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("SHOPPING");
        assertThat(post(SHOPPER, "/api/shopper/orders/" + orderId + "/items/" + items.get(1) + "/sold-out"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("CANCELED");

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT cancel_reason, refund_amount, approved_amount, final_amount FROM orders WHERE id = ?", orderId);
        assertThat(row.get("cancel_reason")).isEqualTo("ALL_SOLD_OUT");
        assertThat(row.get("refund_amount")).isEqualTo(row.get("approved_amount"));
        assertThat(row.get("final_amount")).isEqualTo(0);
        assertThat(jdbc.queryForObject(
                "SELECT changed_by FROM order_status_history WHERE order_id = ? AND status = 'CANCELED'",
                Long.class, orderId)).isNull();
    }

    @Test
    void 수락_전_주문은_승인된_쇼퍼만_열고_고객_연락처와_상세_주소는_수락한_뒤에_보인다() {
        long orderId = insertOrder("PLACED", null, 24990);
        jdbc.update("UPDATE orders SET request_note = '공동현관 1234' WHERE id = ?", orderId);
        String order = "/api/shopper/orders/" + orderId;

        assertThat(get(SHOPPER, order)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("PLACED");
            json.assertThat().extractingPath("$.customerPhone").isNull();
            json.assertThat().extractingPath("$.requestNote").isNull();
            json.assertThat().extractingPath("$.address").asString().hasSizeLessThan(12);
        });
        assertThat(get(PENDING_SHOPPER, order))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");

        assertThat(post(SHOPPER, order + "/accept")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.customerPhone").isNotNull();
            json.assertThat().extractingPath("$.requestNote").isEqualTo("공동현관 1234");
        });
    }

    @Test
    void 회원권_승인_전_쇼퍼는_MEMBERSHIP_NOT_APPROVED_로_거부한다() {
        assertThat(get(PENDING_SHOPPER, "/api/shopper/orders/available"))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");
    }

    @Test
    void 승인이_만료된_쇼퍼는_새_주문은_못_맡지만_이미_맡은_주문은_끝까지_처리한다() {
        long shopper = insertApprovedShopper();
        jdbc.update("UPDATE shopper_membership SET reviewed_at = NOW() - INTERVAL 2 YEAR WHERE user_id = ?", shopper);

        long newOrder = insertOrder("PLACED", null, 24990);
        assertThat(post(shopper, "/api/shopper/orders/" + newOrder + "/accept"))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");

        long orderId = insertOrder("ASSIGNED", shopper, 24990, 16990);
        List<Long> items = itemIds(orderId);
        String order = "/api/shopper/orders/" + orderId;
        assertThat(get(shopper, "/api/shopper/orders"))
                .hasStatusOk().bodyJson().extractingPath("$[0].id").isEqualTo((int) orderId);
        assertThat(get(shopper, order)).hasStatusOk();
        // 승인된 쇼퍼라도 남의 주문은 처리할 수 없다
        assertThat(post(SHOPPER, order + "/pay"))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(postJson(shopper, order + "/arrive",
                "{\"latitude\":" + STORE_LAT + ",\"longitude\":" + STORE_LNG + "}")).hasStatusOk();
        assertThat(post(shopper, order + "/items/" + items.get(0) + "/pick")).hasStatusOk();
        assertThat(post(shopper, order + "/items/" + items.get(1) + "/sold-out")).hasStatusOk();
        assertThat(uploadReceipt(shopper, orderId, "1", "24990")).hasStatusOk();
        assertThat(post(shopper, order + "/pay")).hasStatusOk();
        assertThat(post(shopper, order + "/depart")).hasStatusOk();
        assertThat(doorDelivered(shopper, orderId))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
    }

    // ---- 도우미 ----

    private int totalOrderCount(long productId) {
        return jdbc.queryForObject("SELECT total_order_count FROM product WHERE id = ?", Integer.class, productId);
    }

    private int stampCount(long userId) {
        return jdbc.queryForObject("SELECT stamp_count FROM users WHERE id = ?", Integer.class, userId);
    }

    /** 영수증 업로드: image(잘라낸 사진) + matchedCount·recognizedTotal(폰이 계산한 요약). */
    private MvcTestResult uploadReceipt(long userId, long orderId, String matchedCount, String recognizedTotal) {
        MockMultipartFile image = new MockMultipartFile("image", "receipt.jpg", "image/jpeg", new byte[] {1, 2, 3});
        return mvc.post().uri("/api/shopper/orders/" + orderId + "/receipt").multipart().file(image)
                .param("matchedCount", matchedCount).param("recognizedTotal", recognizedTotal)
                .header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult upload(long orderId, String action, MockMultipartFile file) {
        return mvc.post().uri("/api/shopper/orders/" + orderId + action).multipart().file(file)
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult doorDelivered(long userId, long orderId) {
        MockMultipartFile photo = new MockMultipartFile("photo", "door.jpg", "image/jpeg", new byte[] {1, 2, 3});
        return mvc.post().uri("/api/shopper/orders/" + orderId + "/door-delivered").multipart().file(photo)
                .header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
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

    /** 고객 2 의 문 앞 배송 주문을 만든다(매장 1 에서 약 1.3km). 단가만 다른 품목을 수량 1 로 넣는다. */
    private long insertOrder(String status, Long shopperId, int... unitPrices) {
        int itemAmount = 0;
        for (int p : unitPrices) {
            itemAmount += p;
        }
        int fee = itemAmount / 10;
        int deliveryFee = 3500;
        Map<String, Object> order = new java.util.HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("request_note", "문 앞에 두고 벨 눌러 주세요");
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", itemAmount);
        order.put("fee", fee);
        order.put("delivery_fee", deliveryFee);
        order.put("approved_amount", itemAmount + fee + deliveryFee);
        long orderId = new SimpleJdbcInsert(jdbc).withTableName("orders")
                .usingColumns(order.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(order).longValue();
        for (int p : unitPrices) {
            jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                    + "VALUES (?, 124, '테스트 상품', 1, ?)", orderId, p);
        }
        return orderId;
    }

    private long insertApprovedShopper() {
        long id = new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", "shopper-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", "x", "name", "테스트쇼퍼", "phone", "010-0000-9999", "role", "SHOPPER"))
                .longValue();
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status) VALUES (?, '/x.jpg', 'APPROVED')",
                id);
        return id;
    }

    private List<Long> itemIds(long orderId) {
        return jdbc.queryForList("SELECT id FROM order_item WHERE order_id = ? ORDER BY id", Long.class, orderId);
    }

    private int approvedAmount(long orderId) {
        return jdbc.queryForObject("SELECT approved_amount FROM orders WHERE id = ?", Integer.class, orderId);
    }
}
