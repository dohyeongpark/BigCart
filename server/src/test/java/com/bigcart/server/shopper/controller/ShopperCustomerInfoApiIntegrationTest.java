package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.TestImages;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 쇼퍼에게 고객 전화번호·요청 사항·전체 주소를 언제 주는지 보는 통합 테스트 (실제 MySQL).
 * 담당 쇼퍼가 맡아 일하는 동안(ASSIGNED~DELIVERING)에만 주고, 수락 전과 배달 완료·취소 뒤에는 주지 않는다.
 * 쇼퍼 3 은 승인된 쇼퍼다. 소분 방은 신라면(상품 124)을 나누고, 배송지 좌표는 ShopperSplitRoomApiIntegrationTest 와 같다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class ShopperCustomerInfoApiIntegrationTest {

    static final long SHOPPER = 3;
    static final long PRODUCT = 124;
    static final String AT_STORE = "{\"latitude\":35.9063700,\"longitude\":128.6180920}";

    static final String PHONE = "010-5555-0199";
    static final String NOTE = "공동현관 비밀번호 1234#";
    static final String ADDRESS = "대구광역시 북구 복현로 100 가상아파트 101동 1001호";
    static final String NEIGHBORHOOD = "대구광역시 북구 복현로";

    /** 소분 방의 배송지 셋. 매장에서 1,016m · 3,328m · 4,296m 떨어져 있다. */
    static final String NEAR = "대구광역시 북구 대현로 24 302호";
    static final String MIDDLE = "대구광역시 북구 침산로 1 101동";
    static final String FAR = "대구광역시 중구 동인로 3 805호";
    static final String NEAR_NEIGHBORHOOD = "대구광역시 북구 대현로";
    static final String MIDDLE_NEIGHBORHOOD = "대구광역시 북구 침산로";
    static final String FAR_NEIGHBORHOOD = "대구광역시 중구 동인로";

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

    /** 모집 마감 전으로 멈춘다. 1분마다 도는 자동 취소가 테스트의 방을 건드리지 않는다. */
    @BeforeEach
    void stopClock() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    // ---- 일반 주문 ----

    @Test
    void 일반_주문은_수락부터_배송_중까지만_전화번호와_요청_사항과_전체_주소를_준다() {
        long orderId = insertOrder("PLACED", null);
        String order = order(orderId);

        assertHidden(get(order), "PLACED", NEIGHBORHOOD);
        assertVisible(post(order + "/accept"), "ASSIGNED", ADDRESS);
        assertVisible(postJson(order + "/arrive", AT_STORE), "SHOPPING", ADDRESS);
        assertVisible(post(order + "/items/" + itemId(orderId) + "/pick"), "SHOPPING", ADDRESS);
        assertVisible(post(order + "/pay"), "PAID", ADDRESS);
        assertVisible(post(order + "/depart"), "DELIVERING", ADDRESS);
        assertVisible(get(order), "DELIVERING", ADDRESS);
        // 배달을 마친 응답부터 주지 않는다
        assertHidden(doorDelivered(orderId), "COMPLETED", NEIGHBORHOOD);
        assertHidden(get(order), "COMPLETED", NEIGHBORHOOD);
    }

    @Test
    void 전_품목이_품절돼_취소된_주문은_전화번호와_요청_사항을_주지_않는다() {
        long orderId = insertOrder("SHOPPING", SHOPPER);
        String order = order(orderId);
        assertVisible(get(order), "SHOPPING", ADDRESS);

        assertHidden(post(order + "/items/" + itemId(orderId) + "/sold-out"), "CANCELED", NEIGHBORHOOD);
        assertHidden(get(order), "CANCELED", NEIGHBORHOOD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ASSIGNED", "SHOPPING", "PAID", "DELIVERING"})
    void 담당_쇼퍼가_맡아_일하는_상태에서는_고객_정보를_준다(String status) {
        long orderId = insertOrder(status, SHOPPER);

        assertVisible(get(order(orderId)), status, ADDRESS);
    }

    /** 담당 쇼퍼는 끝난 주문도 계속 열 수 있다. 그래서 끝난 주문에는 고객 정보를 남기지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"COMPLETED", "CANCELED"})
    void 끝난_주문은_담당_쇼퍼가_다시_열어도_고객_정보가_없다(String status) {
        long orderId = insertOrder(status, SHOPPER);

        assertHidden(get(order(orderId)), status, NEIGHBORHOOD);
        assertThat(get("/api/shopper/orders")).hasStatusOk().bodyJson()
                .extractingPath("$[?(@.id == " + orderId + ")].destination").asArray().containsExactly(NEIGHBORHOOD);
    }

    // ---- 소분 주문 ----

    /** 주문한 순서(중간, 가까운 곳, 먼 곳)와 배달 순서(가까운 순)가 다르다. */
    @Test
    void 소분_방의_배송지는_주문마다_그_주문의_상태로_가리고_배달_순서는_그대로다() {
        long room = insertRoom();
        long middle = insertStop(room, MIDDLE, "35.8890", "128.5880", 12);
        long near = insertStop(room, NEAR, "35.9000", "128.6100", 10);
        long far = insertStop(room, FAR, "35.8690", "128.6060", 8);
        List<Object> stopOrder = List.of((int) near, (int) middle, (int) far);
        List<String> neighborhoods = List.of(NEAR_NEIGHBORHOOD, MIDDLE_NEIGHBORHOOD, FAR_NEIGHBORHOOD);
        List<String> addresses = List.of(NEAR, MIDDLE, FAR);
        List<Integer> distances = List.of(1016, 3328, 4296);

        // 수락 전: 어느 배송지도 동네까지만 보인다
        MvcTestResult placed = get(order(middle));
        assertHidden(placed, "PLACED", MIDDLE_NEIGHBORHOOD);
        assertStops(placed, stopOrder, neighborhoods, Arrays.asList(null, null, null));

        // 수락부터 배송 출발까지: 방의 배송지가 모두 전체 주소와 거리로 보인다
        MvcTestResult assigned = post(order(middle) + "/accept");
        assertVisible(assigned, "ASSIGNED", MIDDLE);
        assertStops(assigned, stopOrder, addresses, distances);
        MvcTestResult shopping = postJson(order(middle) + "/arrive", AT_STORE);
        assertVisible(shopping, "SHOPPING", MIDDLE);
        assertStops(shopping, stopOrder, addresses, distances);
        assertThat(post(order(middle) + "/items/" + shopItemId(middle) + "/pick")).hasStatusOk();
        MvcTestResult paid = post(order(middle) + "/pay");
        assertVisible(paid, "PAID", MIDDLE);
        assertStops(paid, stopOrder, addresses, distances);
        MvcTestResult delivering = post(order(middle) + "/depart");
        assertVisible(delivering, "DELIVERING", MIDDLE);
        assertStops(delivering, stopOrder, addresses, distances);

        // 첫 배송지를 마치면 그 배송지만 동네까지로 돌아가고 거리도 주지 않는다. 남은 배송지와 순서는 그대로다
        List<String> afterFirst = List.of(NEAR_NEIGHBORHOOD, MIDDLE, FAR);
        List<Integer> distancesAfterFirst = Arrays.asList(null, 3328, 4296);
        MvcTestResult firstDone = doorDelivered(near);
        assertHidden(firstDone, "COMPLETED", NEAR_NEIGHBORHOOD);
        assertStops(firstDone, stopOrder, afterFirst, distancesAfterFirst);
        assertThat(firstDone).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.splitRoom.status").isEqualTo("DELIVERING");
            json.assertThat().extractingPath("$.splitRoom.orders[*].status").asArray()
                    .containsExactly("COMPLETED", "DELIVERING", "DELIVERING");
        });
        // 아직 배달 중인 주문으로 열어도, 내 주문 목록으로 보아도 마친 배송지는 가려져 있다
        MvcTestResult next = get(order(middle));
        assertVisible(next, "DELIVERING", MIDDLE);
        assertStops(next, stopOrder, afterFirst, distancesAfterFirst);
        String row = "$[?(@.id == " + middle + ")].splitRoom.orders[*]";
        assertThat(get("/api/shopper/orders")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath(row + ".orderId").asArray().containsExactlyElementsOf(stopOrder);
            json.assertThat().extractingPath(row + ".address").asArray().containsExactlyElementsOf(afterFirst);
            json.assertThat().extractingPath(row + ".distanceFromStoreM").asArray()
                    .containsExactlyElementsOf(distancesAfterFirst);
        });

        // 모두 마치면 방 전체가 동네까지만 남는다
        assertThat(doorDelivered(middle)).hasStatusOk();
        MvcTestResult allDone = doorDelivered(far);
        assertHidden(allDone, "COMPLETED", FAR_NEIGHBORHOOD);
        assertStops(allDone, stopOrder, neighborhoods, Arrays.asList(null, null, null));
        assertThat(allDone).bodyJson().extractingPath("$.splitRoom.status").isEqualTo("COMPLETED");
        assertThat(body(allDone)).doesNotContain("302호", "101동", "805호");
    }

    @Test
    void 소분_방의_상품이_품절돼_모두_취소되면_배송지는_동네까지만_보인다() {
        long room = insertRoom();
        long near = insertStop(room, NEAR, "35.9000", "128.6100", 18);
        long far = insertStop(room, FAR, "35.8690", "128.6060", 12);
        assertThat(post(order(near) + "/accept")).hasStatusOk();
        assertThat(postJson(order(near) + "/arrive", AT_STORE)).hasStatusOk();

        MvcTestResult canceled = post(order(near) + "/items/" + shopItemId(near) + "/sold-out");

        assertHidden(canceled, "CANCELED", NEAR_NEIGHBORHOOD);
        assertStops(canceled, List.of((int) near, (int) far), List.of(NEAR_NEIGHBORHOOD, FAR_NEIGHBORHOOD),
                Arrays.asList(null, null));
        assertThat(canceled).bodyJson().extractingPath("$.splitRoom.orders[*].status").asArray()
                .containsExactly("CANCELED", "CANCELED");
    }

    // ---- 도우미 ----

    /** 전화번호·요청 사항이 있고 주소가 전체로 온다. */
    private static void assertVisible(MvcTestResult result, String status, String address) {
        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo(status);
            json.assertThat().extractingPath("$.customerPhone").isEqualTo(PHONE);
            json.assertThat().extractingPath("$.requestNote").isEqualTo(NOTE);
            json.assertThat().extractingPath("$.address").isEqualTo(address);
        });
    }

    /** 전화번호·요청 사항이 없고 주소는 동네까지만 온다. 응답의 다른 자리에도 전화번호와 요청 사항이 없다. */
    private static void assertHidden(MvcTestResult result, String status, String neighborhood) {
        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo(status);
            json.assertThat().extractingPath("$.customerPhone").isNull();
            json.assertThat().extractingPath("$.requestNote").isNull();
            json.assertThat().extractingPath("$.address").isEqualTo(neighborhood);
        });
        assertThat(body(result)).doesNotContain(PHONE, NOTE);
    }

    /** 소분 방의 배송지 순서와 배송지마다의 주소·거리. */
    private static void assertStops(MvcTestResult result, List<Object> orderIds, List<String> addresses,
                                    List<Integer> distances) {
        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.splitRoom.orders[*].orderId").asArray()
                    .containsExactlyElementsOf(orderIds);
            json.assertThat().extractingPath("$.splitRoom.orders[*].address").asArray()
                    .containsExactlyElementsOf(addresses);
            json.assertThat().extractingPath("$.splitRoom.orders[*].distanceFromStoreM").asArray()
                    .containsExactlyElementsOf(distances);
        });
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static String order(long orderId) {
        return "/api/shopper/orders/" + orderId;
    }

    private long itemId(long orderId) {
        return jdbc.queryForObject("SELECT id FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    /** 쇼퍼 앱처럼 주문 상세의 items 에서 살 묶음의 품목 id 를 고른다. */
    private long shopItemId(long orderId) {
        List<Number> ids = JsonPath.read(body(get(order(orderId))), "$.items[*].orderItemId");
        return ids.getFirst().longValue();
    }

    /** 다 찬 소분 방(신라면 30개, 개당 900원). */
    private long insertRoom() {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", 2, "title", "라면 한 봉지도 좋아요",
                "status", "FULL", "delivery_date", "2026-12-26", "closes_at", "2026-12-26 00:00:00"));
        jdbc.update("INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price) "
                + "SELECT ?, id, price, share_unit_count, CEIL(price / share_unit_count / 100) * 100 "
                + "FROM product WHERE id = ?", roomId, PRODUCT);
        return roomId;
    }

    /** 일반 주문 한 건(신라면 1묶음). 매장에서 약 1.3km 떨어진 곳이다. */
    private long insertOrder(String status, Long shopperId) {
        return insertOrder(null, status, shopperId, ADDRESS, "35.8945", "128.6205", 1, 24990);
    }

    /** 소분 방의 수락 전 주문 한 건이자 배송지 한 곳. */
    private long insertStop(long roomId, String address, String lat, String lng, int quantity) {
        return insertOrder(roomId, "PLACED", null, address, lat, lng, quantity, 900);
    }

    /** 주문마다 새 고객을 만든다. 고객의 전화번호와 주문의 요청 사항은 모든 주문이 같다. */
    private long insertOrder(Long roomId, String status, Long shopperId, String address, String lat, String lng,
                             int quantity, int unitPrice) {
        long customer = insert("users", Map.of("email", "info-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", "김가림", "phone", PHONE, "role", "CUSTOMER"));
        int itemAmount = unitPrice * quantity;
        int fee = (itemAmount / 10 + 99) / 100 * 100;
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", customer);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("status", status);
        order.put("address", address);
        order.put("address_lat", new BigDecimal(lat));
        order.put("address_lng", new BigDecimal(lng));
        order.put("request_note", NOTE);
        order.put("delivery_date", "2026-12-26");
        order.put("delivery_time", roomId == null ? "16:00" : null);
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", itemAmount);
        order.put("fee", fee);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", itemAmount + fee + 3500);
        long orderId = insert("orders", order);
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "SELECT ?, id, name, ?, ? FROM product WHERE id = ?", orderId, quantity, unitPrice, PRODUCT);
        return orderId;
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult post(String uri) {
        return mvc.post().uri(uri).header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult postJson(String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult doorDelivered(long orderId) {
        MockMultipartFile photo = new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg());
        return mvc.post().uri(order(orderId) + "/door-delivered").multipart().file(photo)
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }
}
